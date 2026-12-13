package marmot.config;

public record ServerOperator(String name, String uuid) {

    public String entry() {
        return name + ":" + uuid;
    }
}
