package client;

import com.google.gson.Gson;
import jakarta.websocket.*;
import server.Server;
import websocket.commands.UserGameCommand;
import websocket.messages.ServerMessage;

import java.io.IOException;
import java.net.URI;

public class WebsocketCommunicator extends Endpoint {
    private final Session session;
    private final ServerMessageObserver observer;
    private final Gson gson;

    public WebsocketCommunicator(String url, ServerMessageObserver observer, Gson gson) throws Exception {
        this.observer = observer;
        this.gson = gson;

        URI uri = new URI(url.replaceFirst("^http", "ws") + "/ws");
        WebSocketContainer container = ContainerProvider.getWebSocketContainer();
        this.session = container.connectToServer(this,uri);
        this.session.addMessageHandler(new MessageHandler.Whole<String>(){
            @Override
            public void onMessage(String message){
                try {
                    ServerMessage serverMessage = gson.fromJson(message, ServerMessage.class);
                    if (observer != null) {
                        observer.notify(serverMessage);
                    }
                } catch (Throwable t) {
                    System.err.println("[WS onMessage error] raw:" + message);
                    t.printStackTrace();
                }
            }
        });
    }

    @Override
    public void onError(Session session, Throwable thr){
        System.err.println("[WS onError]");
        if (thr != null){
            thr.printStackTrace();
        }
    }
    @Override
    public void onOpen(Session session, EndpointConfig config) {
    }

    @Override
    public void onClose(Session session, CloseReason closeReason) {
        System.out.println("\n[WS closed] " + closeReason);
    }
    public void sendCommand(UserGameCommand command) throws IOException {
        if (session == null || !session.isOpen()){
            throw new IOException("The connection has been closed.");
        }
        session.getBasicRemote().sendText(gson.toJson(command));
    }
    public void close() throws IOException {
        if (session != null && session.isOpen()) {
            session.close();
        }
    }
}
