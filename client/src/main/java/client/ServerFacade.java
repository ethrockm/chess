package client;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonDeserializer;
import model.AuthData;

import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.*;
import com.google.gson.Gson;
import websocket.commands.UserGameCommand;
import websocket.messages.ErrorMessage;
import websocket.messages.LoadGameMessage;
import websocket.messages.NotificationMessage;
import websocket.messages.ServerMessage;

import java.util.Collection;

public class ServerFacade {
    private final String serverURL;
    private static final Gson gson = new Gson();
    private WebsocketCommunicator wsCommunicator;
    public ServerFacade(int port){
        this.serverURL = "http://localhost:" + port;
    }


    public AuthData login(String username, String password) throws Exception {
        URL url = new URI(serverURL + "/session").toURL();
        HttpURLConnection http = (HttpURLConnection) url.openConnection();
        http.setRequestMethod("POST");
        http.setDoOutput(true);
        http.setRequestProperty("Content-Type", "application/json");

        LoginRequest request = new LoginRequest(username, password);
        String jsonBody = gson.toJson(request);
        try (OutputStream os = http.getOutputStream()){
            os.write(jsonBody.getBytes());
        }

        if (http.getResponseCode() != 200){
            throw new Exception("Credentials not found");
        }
        try (InputStream is = http.getInputStream()){
            return gson.fromJson(new InputStreamReader(is), AuthData.class);
        }
    }

    public AuthData register(String username, String password, String email) throws Exception {
        URL url = new URI(serverURL + "/user").toURL();
        HttpURLConnection http = (HttpURLConnection) url.openConnection();
        http.setRequestMethod("POST");
        http.setDoOutput(true);
        http.setRequestProperty("Content-Type", "application/json");

        RegisterRequest request = new RegisterRequest(username, password, email);
        String jsonBody = gson.toJson(request);
        try (OutputStream os = http.getOutputStream()){
            os.write(jsonBody.getBytes());
        }

        if (http.getResponseCode() != 200){
            throw new Exception("User already taken");
        }
        try (InputStream is = http.getInputStream()){
            return gson.fromJson(new InputStreamReader(is), AuthData.class);
        }
    }

    public void logout(String authToken) throws Exception {
        URL url = new URI(serverURL + "/session").toURL();
        HttpURLConnection http = (HttpURLConnection) url.openConnection();
        http.setRequestMethod("DELETE");
        http.setRequestProperty("Authorization", authToken);
        http.connect();

        if (http.getResponseCode() != 200){
            throw new Exception("Missing Authorization");
        }
    }

    public int createGame(String gameName, String authToken) throws Exception {
        URL url = new URI(serverURL + "/game").toURL();
        HttpURLConnection http = (HttpURLConnection) url.openConnection();
        http.setRequestMethod("POST");
        http.setDoOutput(true);
        http.setRequestProperty("Content-Type", "application/json");
        http.setRequestProperty("Authorization", authToken);

        CreateGameRequest request = new CreateGameRequest(gameName);
        String jsonBody = gson.toJson(request);
        try (OutputStream os = http.getOutputStream()){
            os.write(jsonBody.getBytes());
        }

        if (http.getResponseCode() != 200){
            throw new Exception("Could not create game");
        }
        try (InputStream is = http.getInputStream()){
            CreateGameResult result = gson.fromJson(new InputStreamReader(is), CreateGameResult.class);
            return result.gameID();
        }
    }

    public Collection<GameInfo> listGame(String authToken) throws Exception {
        URL url = new URI(serverURL + "/game").toURL();
        HttpURLConnection http = (HttpURLConnection) url.openConnection();
        http.setRequestMethod("GET");
        http.setRequestProperty("Authorization", authToken);
        http.connect();

        if (http.getResponseCode() != 200){
            throw new Exception("Could not list games");
        }
        try (InputStream is = http.getInputStream()){
            ListGameResult result = gson.fromJson(new InputStreamReader(is), ListGameResult.class);
            return result.games();
        }
    }

    public void joinGame(String playerColor, int gameID, String authToken) throws Exception {
        URL url = new URI(serverURL + "/game").toURL();
        HttpURLConnection http = (HttpURLConnection) url.openConnection();
        http.setRequestMethod("PUT");
        http.setDoOutput(true);
        http.setRequestProperty("Content-Type", "application/json");
        http.setRequestProperty("Authorization", authToken);

        JoinGameRequest request = new JoinGameRequest(playerColor,gameID);
        String jsonBody = gson.toJson(request);
        try (OutputStream os = http.getOutputStream()){
            os.write(jsonBody.getBytes());
        }

        if (http.getResponseCode() != 200){
            throw new Exception("Cannot join this game with this player color");
        }
    }

    public void clear() throws Exception {
        URL url = new URI(serverURL + "/db").toURL();
        HttpURLConnection http = (HttpURLConnection) url.openConnection();
        http.setRequestMethod("DELETE");
        http.connect();

        if (http.getResponseCode() != 200){
            throw new Exception("Cannot clear");
        }
    }

    public void connectWebSocket(ServerMessageObserver observer) throws Exception {
        this.wsCommunicator = new WebsocketCommunicator(serverURL, observer, createMessageGson());
    }

    public void sendCommand(UserGameCommand command) throws Exception {
        if (wsCommunicator == null) {
            throw new IllegalStateException("WebSocket is not connected");
        }
        wsCommunicator.sendCommand(command);
    }

    public void disconnectWebSocket() throws Exception {
        if (wsCommunicator != null) {
            wsCommunicator.close();
            this.wsCommunicator = null;
        }
    }

    private static Gson createMessageGson() {
        GsonBuilder builder = new GsonBuilder();
        JsonDeserializer<ServerMessage> deserializer = (json, typeOfT, context) -> {
            String typeName = json.getAsJsonObject().get("serverMessageType").getAsString();
            ServerMessage.ServerMessageType type = ServerMessage.ServerMessageType.valueOf(typeName);
            return switch (type) {
                case LOAD_GAME -> context.deserialize(json, LoadGameMessage.class);
                case NOTIFICATION -> context.deserialize(json, NotificationMessage.class);
                case ERROR -> context.deserialize(json, ErrorMessage.class);
            };
        };
        builder.registerTypeAdapter(ServerMessage.class, deserializer);
        return builder.create();
    }
}
