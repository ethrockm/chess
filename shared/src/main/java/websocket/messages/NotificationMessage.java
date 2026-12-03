package websocket.messages;

import chess.ChessGame;

import java.util.Objects;

public class NotificationMessage extends ServerMessage{
    public ChessGame game;

    public NotificationMessage(ChessGame game){
        super(ServerMessageType.NOTIFICATION);
        this.game = game;
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        if (!super.equals(o)) {
            return false;
        }
        NotificationMessage that = (NotificationMessage) o;
        return Objects.equals(game, that.game);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), game);
    }
}
