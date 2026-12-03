package websocket.messages;

import com.google.gson.*;

public class ServerMessageGson {
    public static Gson createGson() {
        GsonBuilder builder = new GsonBuilder();

        JsonDeserializer<ServerMessage> deserializer = (json, typeOfT, context) -> {
            JsonObject obj = json.getAsJsonObject();
            String typeStr = obj.has("serverMessageType") ? obj.get("serverMessageType").getAsString() : null;
            if(typeStr == null){
                throw new JsonParseException("Missing serverMessageType in ServerMessage");
            }
            ServerMessage.ServerMessageType type = ServerMessage.ServerMessageType.valueOf(typeStr);
            return switch (type) {
                case LOAD_GAME -> context.deserialize(json, LoadGameMessage.class);
                case ERROR -> context.deserialize(json, ErrorMessage.class);
                case NOTIFICATION -> context.deserialize(json, NotificationMessage.class);
            };
        };
        builder.registerTypeAdapter(ServerMessage.class, deserializer);
        return builder.create();
    }
}
