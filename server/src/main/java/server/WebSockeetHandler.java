package server;

import dataaccess.AuthDAO;
import dataaccess.GameDAO;
import io.javalin.websocket.WsConfig;

public class WebSockeetHandler {
    public WebSockeetHandler(AuthDAO authDAO, GameDAO gameDAO) {
    }

    public void configure(WsConfig wsConfig) {
    }
}
