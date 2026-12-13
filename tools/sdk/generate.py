#!/usr/bin/env python3
import re
import shutil
import subprocess
import sys
from pathlib import Path

import yaml

ROOT = Path(__file__).resolve().parents[2]
SPEC = yaml.safe_load((ROOT / "api" / "openapi.yaml").read_text())
SCHEMAS = SPEC["components"]["schemas"]
RESPONSES = SPEC["components"]["responses"]
HEADER = "Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit."


def pascal(name):
    return name[0].upper() + name[1:]


def ref_name(ref):
    return ref.rsplit("/", 1)[1]


def constant(value):
    return re.sub(r"[^A-Za-z0-9]+", "_", value).upper()


class Prop:
    def __init__(self, owner, name, schema, required):
        self.owner = owner
        self.name = name
        self.schema = schema
        self.required = required
        self.description = schema.get("description", "").strip()


def enums():
    found = {}
    for name, schema in SCHEMAS.items():
        if "enum" in schema:
            found[name] = schema["enum"]
        for prop, sub in schema.get("properties", {}).items():
            if "enum" in sub:
                found[name + pascal(prop)] = sub["enum"]
    return found


ENUMS = enums()
OBJECTS = [name for name, schema in SCHEMAS.items() if schema.get("type") == "object"]
REQUESTS = [name for name in OBJECTS if SCHEMAS[name].get("additionalProperties") is False]


def props(name):
    schema = SCHEMAS[name]
    required = set(schema.get("required", []))
    return [Prop(name, key, sub, key in required) for key, sub in schema.get("properties", {}).items()]


def kind(prop):
    s = prop.schema
    if "$ref" in s:
        target = ref_name(s["$ref"])
        return ("enum", target) if target in ENUMS else ("object", target)
    if "enum" in s:
        return ("enum", prop.owner + pascal(prop.name))
    t = s.get("type")
    if t == "string":
        return ("instant", None) if s.get("format") == "date-time" else ("string", None)
    if t == "integer":
        return ("long", None) if s.get("format") == "int64" else ("int", None)
    if t == "number":
        return ("double", None)
    if t == "boolean":
        return ("boolean", None)
    if t == "array":
        item = s["items"]
        if "$ref" in item:
            return ("objects", ref_name(item["$ref"]))
        return ("strings", None)
    if t == "object":
        return ("stringmap", None)
    raise ValueError(f"unsupported schema {prop.owner}.{prop.name}: {s}")


class Operation:
    def __init__(self, path, method, op, shared):
        self.path = path
        self.method = method.upper()
        self.id = op["operationId"]
        self.summary = op.get("summary", "").strip()
        self.params = [p for p in shared + op.get("parameters", [])]
        self.path_params = []
        self.query_params = []
        for p in self.params:
            if "$ref" in p:
                p = SPEC["components"]["parameters"][ref_name(p["$ref"])]
            (self.path_params if p["in"] == "path" else self.query_params).append(p)
        body = op.get("requestBody")
        self.body = None
        if body:
            self.body = ref_name(body["content"]["application/json"]["schema"]["$ref"])
        self.results = {}
        self.result = None
        for status, response in op["responses"].items():
            if "$ref" in response:
                continue
            content = response.get("content")
            if not content:
                self.results[int(status)] = ("none", None)
                self.result = self.result or ("none", None)
                continue
            if "application/json" in content:
                schema = content["application/json"]["schema"]
                result = ("object", ref_name(schema["$ref"])) if "$ref" in schema else ("json", None)
            else:
                result = ("text", None)
            self.results[int(status)] = result
            if self.result is None:
                self.result = result


def operations():
    found = []
    for path, item in SPEC["paths"].items():
        shared = item.get("parameters", [])
        for method in ("get", "post", "patch", "delete"):
            if method in item:
                found.append(Operation(path, method, item[method], shared))
    return found


OPERATIONS = operations()


def java_type(prop, boxed):
    k, target = kind(prop)
    primitive = {"int": ("int", "Integer"), "long": ("long", "Long"), "double": ("double", "Double"),
                 "boolean": ("boolean", "Boolean")}
    if k in primitive:
        return primitive[k][1] if boxed else primitive[k][0]
    return {"string": "String", "instant": "Instant", "enum": target, "object": target,
            "objects": f"List<{target}>", "strings": "List<String>", "stringmap": "Map<String, String>"}[k]


def java_read(prop):
    k, target = kind(prop)
    req = "true" if prop.required else "false"
    key = f'"{prop.name}"'
    reads = {
        "string": f"Json.string(json, {key}, {req})",
        "instant": f"Json.instant(json, {key}, {req})",
        "int": f"Json.integer(json, {key}, {req})",
        "long": f"Json.longValue(json, {key}, {req})",
        "double": f"Json.number(json, {key}, {req})",
        "boolean": f"Json.bool(json, {key}, {req})",
        "enum": f"Json.map(json, {key}, {req}, value -> {target}.fromJson(Json.asString(value, {key})))",
        "object": f"Json.map(json, {key}, {req}, {target}::fromJson)",
        "objects": f"Json.list(json, {key}, {req}, {target}::fromJson)",
        "strings": f"Json.list(json, {key}, {req}, value -> Json.asString(value, {key}))",
        "stringmap": f"Json.stringMap(json, {key}, {req})",
    }
    return reads[k]


def java_write(prop):
    k, _ = kind(prop)
    value = prop.name
    if k == "enum":
        return f"{value}.value()"
    if k == "object":
        return f"{value}.toJson()"
    if k == "objects":
        return f"{value}.stream().map(item -> item.toJson()).toList()"
    if k == "instant":
        return f"{value}.toString()"
    return value


def java_doc(text, indent):
    if not text:
        return ""
    text = " ".join(text.split()).replace("*/", "* /")
    return f"{indent}/** {text} */\n"


def java_model(name):
    fields = props(name)
    primitive_ok = name not in REQUESTS
    types = {f.name: java_type(f, boxed=not (f.required and primitive_ok)) for f in fields}
    lines = [f"// {HEADER}", "package marmot.sdk.model;", ""]
    imports = {"java.util.LinkedHashMap", "java.util.Map", "marmot.sdk.internal.Json"}
    for f in fields:
        k, _ = kind(f)
        if k in ("objects", "strings"):
            imports.add("java.util.List")
        if k == "instant":
            imports.add("java.time.Instant")
    lines += [f"import {i};" for i in sorted(imports)] + [""]
    doc = SCHEMAS[name].get("description", "")
    if doc:
        lines.append(java_doc(doc, "").rstrip("\n"))
    params = ",\n".join(f"        {types[f.name]} {f.name}" for f in fields)
    lines.append(f"public record {name}(\n{params}) {{")
    lines.append("")
    lines.append(f"    public static {name} fromJson(Object source) {{")
    lines.append(f'        Map<String, Object> json = Json.object(source, "{name}");')
    lines.append(f"        return new {name}(")
    lines.append(",\n".join(f"                {java_read(f)}" for f in fields) + ");")
    lines.append("    }")
    lines.append("")
    lines.append("    public Map<String, Object> toJson() {")
    lines.append("        Map<String, Object> json = new LinkedHashMap<>();")
    for f in fields:
        nullable = not (f.required and primitive_ok) or types[f.name][0].isupper()
        put = f'json.put("{f.name}", {java_write(f)});'
        if nullable:
            lines.append(f"        if ({f.name} != null) {{")
            lines.append(f"            {put}")
            lines.append("        }")
        else:
            lines.append(f"        {put}")
    lines.append("        return json;")
    lines.append("    }")
    if name in REQUESTS:
        lines += java_builder(name, fields, types)
    lines.append("}")
    return "\n".join(lines) + "\n"


def java_builder(name, fields, types):
    out = ["", "    public static Builder builder() {", "        return new Builder();", "    }", "",
           "    public static final class Builder {"]
    for f in fields:
        out.append(f"        private {types[f.name]} {f.name};")
    out += ["", "        private Builder() {}"]
    for f in fields:
        out.append("")
        if f.description:
            out.append(java_doc(f.description, "        ").rstrip("\n"))
        out.append(f"        public Builder {f.name}({types[f.name]} {f.name}) {{")
        out.append(f"            this.{f.name} = {f.name};")
        out.append("            return this;")
        out.append("        }")
    out += ["", f"        public {name} build() {{"]
    for f in fields:
        if f.required:
            out.append(f"            if ({f.name} == null) {{")
            out.append(f'                throw new IllegalStateException("{name} needs {f.name}");')
            out.append("            }")
    out.append(f"            return new {name}({', '.join(f.name for f in fields)});")
    out += ["        }", "    }"]
    return out


def java_enum(name, values):
    lines = [f"// {HEADER}", "package marmot.sdk.model;", ""]
    doc = SCHEMAS.get(name, {}).get("description", "")
    if doc:
        lines.append(java_doc(doc, "").rstrip("\n"))
    lines.append(f"public enum {name} {{")
    for value in values:
        lines.append(f'    {constant(value)}("{value}"),')
    lines.append('    UNRECOGNIZED("");')
    lines += ["", "    private final String value;", "", f"    {name}(String value) {{",
              "        this.value = value;", "    }", "", "    public String value() {", "        return value;",
              "    }", "", f"    public static {name} fromJson(String value) {{",
              f"        for ({name} candidate : values()) {{",
              "            if (candidate != UNRECOGNIZED && candidate.value.equals(value)) {",
              "                return candidate;", "            }", "        }", "        return UNRECOGNIZED;", "    }",
              "", "    @Override", "    public String toString() {", "        return value;", "    }", "}"]
    return "\n".join(lines) + "\n"


def java_result_type(result):
    k, target = result
    return {"none": "void", "text": "String", "json": "Map<String, Object>", "object": target}[k]


def java_api():
    lines = [f"// {HEADER}", "package marmot.sdk;", "", "import java.util.LinkedHashMap;", "import java.util.Map;",
             "import java.util.Set;", "import marmot.sdk.internal.Json;", "import marmot.sdk.internal.Transport;",
             "import marmot.sdk.model.*;", "",
             "/** One method per operation of the Marmot API. {@link Marmot} wraps it in a friendlier shape. */",
             "public final class MarmotApi {", "    private final Transport transport;", "",
             "    public MarmotApi(Transport transport) {", "        this.transport = transport;", "    }"]
    for op in OPERATIONS:
        args = [f"String {p['name']}" for p in op.path_params]
        if op.body:
            args.append(f"{op.body} body")
        args += [f"Integer {p['name']}" for p in op.query_params]
        result = java_result_type(op.result)
        path = '"' + re.sub(r"\{(\w+)\}", lambda m: f'" + Json.path({m.group(1)}) + "', op.path) + '"'
        path = path.replace(' + ""', "")
        statuses = ", ".join(str(s) for s in op.results)
        lines.append("")
        if op.summary:
            lines.append(java_doc(op.summary, "    ").rstrip("\n"))
        lines.append(f"    public {result} {op.id}({', '.join(args)}) {{")
        lines.append("        Map<String, Object> query = new LinkedHashMap<>();")
        for p in op.query_params:
            lines.append(f"        if ({p['name']} != null) {{")
            lines.append(f'            query.put("{p["name"]}", {p["name"]});')
            lines.append("        }")
        body = "body.toJson()" if op.body else "null"
        call = f'transport.send("{op.method}", {path}, query, {body}, Set.of({statuses}))'
        k, target = op.result
        if k == "none":
            lines.append(f"        {call};")
        elif k == "text":
            lines.append(f"        return Json.asString({call}.body(), \"{op.id}\");")
        elif k == "json":
            lines.append(f"        return Json.object({call}.body(), \"{op.id}\");")
        else:
            lines.append(f"        return {target}.fromJson({call}.body());")
        lines.append("    }")
    lines.append("}")
    return "\n".join(lines) + "\n"


def ts_type(prop):
    k, target = kind(prop)
    return {"string": "string", "instant": "string", "int": "number", "long": "number", "double": "number",
            "boolean": "boolean", "enum": target, "object": target, "objects": f"{target}[]",
            "strings": "string[]", "stringmap": "Record<string, string>"}[k]


def ts_doc(text, indent):
    if not text:
        return ""
    return f"{indent}/** {' '.join(text.split())} */\n"


def ts_models():
    out = [f"// {HEADER}", ""]
    for name, values in ENUMS.items():
        doc = SCHEMAS.get(name, {}).get("description", "")
        out.append(ts_doc(doc, "") + f"export type {name} = " + " | ".join(f'"{v}"' for v in values) + ";")
        out.append("")
    for name in OBJECTS:
        doc = SCHEMAS[name].get("description", "")
        out.append(ts_doc(doc, "") + f"export interface {name} {{")
        for f in props(name):
            out.append(ts_doc(f.description, "  ").rstrip("\n")) if f.description else None
            out.append(f"  {f.name}{'' if f.required else '?'}: {ts_type(f)};")
        out.append("}")
        out.append("")
    return "\n".join(line for line in out if line is not None).rstrip("\n") + "\n"


def ts_result(result):
    k, target = result
    return {"none": "void", "text": "string", "json": "Record<string, unknown>", "object": target}[k]


def ts_api():
    used = sorted({op.body for op in OPERATIONS if op.body} | {op.result[1] for op in OPERATIONS
                                                                if op.result[0] == "object"})
    out = [f"// {HEADER}", "", f"import type {{ {', '.join(used)} }} from \"./models.js\";",
           "import type { Transport } from \"./transport.js\";", "",
           "/** One method per operation of the Marmot API. `Marmot` wraps it in a friendlier shape. */",
           "export class MarmotApi {", "  constructor(private readonly transport: Transport) {}"]
    for op in OPERATIONS:
        args = [f"{p['name']}: string" for p in op.path_params]
        if op.body:
            args.append(f"body: {op.body}")
        args += [f"{p['name']}?: number" for p in op.query_params]
        path = "`" + re.sub(r"\{(\w+)\}", lambda m: "${encodeURIComponent(" + m.group(1) + ")}", op.path) + "`"
        query = "{ " + ", ".join(p["name"] for p in op.query_params) + " }" if op.query_params else "{}"
        statuses = ", ".join(str(s) for s in op.results)
        result = ts_result(op.result)
        out.append("")
        if op.summary:
            out.append(ts_doc(op.summary, "  ").rstrip("\n"))
        out.append(f"  async {op.id}({', '.join(args)}): Promise<{result}> {{")
        body = "body" if op.body else "undefined"
        call = f'this.transport.send("{op.method}", {path}, {query}, {body}, [{statuses}])'
        if op.result[0] == "none":
            out.append(f"    await {call};")
        else:
            out.append(f"    return (await {call}).body as {result};")
        out.append("  }")
    out.append("}")
    return "\n".join(out) + "\n"


GO_INITIALISMS = {"Url": "URL", "Uuid": "UUID", "Cpu": "CPU", "Mb": "MB", "Id": "ID", "Rcon": "RCON",
                  "Api": "API", "Json": "JSON"}


def go_name(name):
    parts = re.findall(r"[A-Z]?[a-z0-9]+|[A-Z]+(?![a-z])", pascal(name))
    return "".join(GO_INITIALISMS.get(p, p) for p in parts)


def go_type(prop):
    k, target = kind(prop)
    base = {"string": "string", "instant": "time.Time", "int": "int", "long": "int64", "double": "float64",
            "boolean": "bool", "enum": target, "object": target, "objects": f"[]{target}",
            "strings": "[]string", "stringmap": "map[string]string"}[k]
    if not prop.required and k not in ("objects", "strings", "stringmap"):
        return "*" + base
    return base


def go_comment(text, indent):
    if not text:
        return ""
    return f"{indent}// {' '.join(text.split())}\n"


def go_models():
    out = [f"// {HEADER}", "", "package marmot", "", 'import "time"', ""]
    for name, values in ENUMS.items():
        doc = SCHEMAS.get(name, {}).get("description", "")
        out.append(go_comment(doc, "") + f"type {name} string")
        out.append("")
        out.append("const (")
        for value in values:
            out.append(f'\t{name}{go_name(constant(value).lower().title().replace("_", ""))} {name} = "{value}"')
        out.append(")")
        out.append("")
    for name in OBJECTS:
        doc = SCHEMAS[name].get("description", "")
        out.append(go_comment(doc, "") + f"type {name} struct {{")
        for f in props(name):
            if f.description:
                out.append(go_comment(f.description, "\t").rstrip("\n"))
            omit = "" if f.required else ",omitempty"
            out.append(f'\t{go_name(f.name)} {go_type(f)} `json:"{f.name}{omit}"`')
        out.append("}")
        out.append("")
    text = "\n".join(out).rstrip("\n") + "\n"
    if "time.Time" not in text.split('import "time"', 1)[1]:
        text = text.replace('import "time"\n\n', "")
    return text


def go_result(result):
    k, target = result
    return {"none": None, "text": "string", "json": "map[string]any", "object": f"*{target}"}[k]


def go_api():
    out = [f"// {HEADER}", "", "package marmot", "", "import (", '\t"context"', '\t"net/url"', '\t"strconv"', ")",
           "", "// API has one method per operation of the Marmot API. Client wraps it in a friendlier shape.",
           "type API struct {", "\tt *transport", "}"]
    uses_strconv = False
    for op in OPERATIONS:
        args = ["ctx context.Context"] + [f"{p['name']} string" for p in op.path_params]
        if op.body:
            args.append(f"body {op.body}")
        args += [f"{p['name']} *int" for p in op.query_params]
        result = go_result(op.result)
        returns = f"({result}, error)" if result else "error"
        path = '"' + re.sub(r"\{(\w+)\}", lambda m: f'" + url.PathEscape({m.group(1)}) + "', op.path) + '"'
        path = path.replace(' + ""', "")
        statuses = ", ".join(str(s) for s in op.results)
        out.append("")
        if op.summary:
            out.append(go_comment(f"{go_name(op.id)}: {op.summary}", "").rstrip("\n"))
        out.append(f"func (a *API) {go_name(op.id)}({', '.join(args)}) {returns} {{")
        out.append("\tquery := url.Values{}")
        for p in op.query_params:
            uses_strconv = True
            out.append(f"\tif {p['name']} != nil {{")
            out.append(f'\t\tquery.Set("{p["name"]}", strconv.Itoa(*{p["name"]}))')
            out.append("\t}")
        body = "body" if op.body else "nil"
        k, target = op.result
        call = f'a.t.send(ctx, "{op.method}", {path}, query, {body}, []int{{{statuses}}}'
        if k == "none":
            out.append(f"\t_, err := {call}, nil)")
            out.append("\treturn err")
        elif k == "text":
            out.append("\tvar text string")
            out.append(f"\t_, err := {call}, &text)")
            out.append("\treturn text, err")
        elif k == "json":
            out.append("\tvar doc map[string]any")
            out.append(f"\t_, err := {call}, &doc)")
            out.append("\treturn doc, err")
        else:
            out.append(f"\tvar result {target}")
            out.append(f"\tif _, err := {call}, &result); err != nil {{")
            out.append("\t\treturn nil, err")
            out.append("\t}")
            out.append("\treturn &result, nil")
        out.append("}")
    text = "\n".join(out) + "\n"
    if not uses_strconv:
        text = text.replace('\t"strconv"\n', "")
    return text


def gofmt(source):
    tool = shutil.which("gofmt")
    if tool is None:
        sys.exit("gofmt is needed to generate the Go SDK, install Go")
    return subprocess.run([tool], input=source, capture_output=True, text=True, check=True).stdout


def outputs():
    files = {}
    java = ROOT / "sdk/java/src/main/java/marmot/sdk"
    for name, values in ENUMS.items():
        files[java / "model" / f"{name}.java"] = java_enum(name, values)
    for name in OBJECTS:
        files[java / "model" / f"{name}.java"] = java_model(name)
    files[java / "MarmotApi.java"] = java_api()
    ts = ROOT / "sdk/typescript/src"
    files[ts / "models.ts"] = ts_models()
    files[ts / "api.ts"] = ts_api()
    go = ROOT / "sdk/go"
    files[go / "models_gen.go"] = gofmt(go_models())
    files[go / "api_gen.go"] = gofmt(go_api())
    return files


def main():
    check = "--check" in sys.argv
    files = outputs()
    stale = []
    model_dir = ROOT / "sdk/java/src/main/java/marmot/sdk/model"
    if model_dir.exists():
        for existing in model_dir.glob("*.java"):
            if existing not in files:
                stale.append(existing)
                if not check:
                    existing.unlink()
    for path, text in files.items():
        if path.exists() and path.read_text() == text:
            continue
        stale.append(path)
        if not check:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(text)
    if check and stale:
        for path in stale:
            print(f"out of date: {path.relative_to(ROOT)}")
        print("run tools/sdk/generate.py and commit the result")
        sys.exit(1)


if __name__ == "__main__":
    main()
