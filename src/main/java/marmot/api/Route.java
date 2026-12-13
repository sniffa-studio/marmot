package marmot.api;

import io.javalin.http.Handler;

record Route(String method, String path, boolean open, Handler handler) {}
