// Generated from api/openapi.yaml by tools/sdk/generate.py. Do not edit.
package marmot.sdk;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import marmot.sdk.internal.Json;
import marmot.sdk.internal.Transport;
import marmot.sdk.model.*;

/** One method per operation of the Marmot API. {@link Marmot} wraps it in a friendlier shape. */
public final class MarmotApi {
    private final Transport transport;

    public MarmotApi(Transport transport) {
        this.transport = transport;
    }

    /** Liveness of the Marmot process */
    public String health() {
        Map<String, Object> query = new LinkedHashMap<>();
        return Json.asString(transport.send("GET", "/healthz", query, null, Set.of(200)).body(), "health");
    }

    /** This document as JSON */
    public Map<String, Object> openApi() {
        Map<String, Object> query = new LinkedHashMap<>();
        return Json.object(transport.send("GET", "/v1/openapi.json", query, null, Set.of(200)).body(), "openApi");
    }

    /** Prometheus metrics of Marmot itself */
    public String metrics() {
        Map<String, Object> query = new LinkedHashMap<>();
        return Json.asString(transport.send("GET", "/metrics", query, null, Set.of(200)).body(), "metrics");
    }

    /** The node Marmot runs on */
    public Node getNode() {
        Map<String, Object> query = new LinkedHashMap<>();
        return Node.fromJson(transport.send("GET", "/v1/node", query, null, Set.of(200)).body());
    }

    /** Every server of this node, from the configuration file and from the API */
    public ServerList listServers() {
        Map<String, Object> query = new LinkedHashMap<>();
        return ServerList.fromJson(transport.send("GET", "/v1/servers", query, null, Set.of(200)).body());
    }

    /** Create a server */
    public Server createServer(CreateServer body) {
        Map<String, Object> query = new LinkedHashMap<>();
        return Server.fromJson(transport.send("POST", "/v1/servers", query, body.toJson(), Set.of(201)).body());
    }

    /** One server */
    public Server getServer(String name) {
        Map<String, Object> query = new LinkedHashMap<>();
        return Server.fromJson(transport.send("GET", "/v1/servers/" + Json.path(name), query, null, Set.of(200)).body());
    }

    /** Start or stop a server, or change its memory, environment or sleep time */
    public Server updateServer(String name, UpdateServer body) {
        Map<String, Object> query = new LinkedHashMap<>();
        return Server.fromJson(transport.send("PATCH", "/v1/servers/" + Json.path(name), query, body.toJson(), Set.of(200)).body());
    }

    /** Delete a server created through the API */
    public void deleteServer(String name) {
        Map<String, Object> query = new LinkedHashMap<>();
        transport.send("DELETE", "/v1/servers/" + Json.path(name), query, null, Set.of(204));
    }

    /** Restart a running server */
    public CommandResult restartServer(String name) {
        Map<String, Object> query = new LinkedHashMap<>();
        return CommandResult.fromJson(transport.send("POST", "/v1/servers/" + Json.path(name) + "/restart", query, null, Set.of(200, 409)).body());
    }

    /** Run a console command over RCON */
    public CommandResult runCommand(String name, Command body) {
        Map<String, Object> query = new LinkedHashMap<>();
        return CommandResult.fromJson(transport.send("POST", "/v1/servers/" + Json.path(name) + "/command", query, body.toJson(), Set.of(200, 409)).body());
    }

    /** The last lines of the server log */
    public Console getConsole(String name, Integer lines) {
        Map<String, Object> query = new LinkedHashMap<>();
        if (lines != null) {
            query.put("lines", lines);
        }
        return Console.fromJson(transport.send("GET", "/v1/servers/" + Json.path(name) + "/console", query, null, Set.of(200)).body());
    }

    /** Start a stopped server because a player wants to join it */
    public Woken wake(Wake body) {
        Map<String, Object> query = new LinkedHashMap<>();
        return Woken.fromJson(transport.send("POST", "/v1/wake", query, body.toJson(), Set.of(200, 202)).body());
    }

    /** Every server with the address a proxy should use for it */
    public Discovery discovery() {
        Map<String, Object> query = new LinkedHashMap<>();
        return Discovery.fromJson(transport.send("GET", "/v1/discovery", query, null, Set.of(200)).body());
    }
}
