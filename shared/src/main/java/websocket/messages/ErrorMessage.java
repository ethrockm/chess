package websocket.messages;

import chess.ChessGame;

import java.util.Objects;

public class ErrorMessage extends ServerMessage{
    public ChessGame game;

    public ErrorMessage(ChessGame game){
        super(ServerMessage.ServerMessageType.ERROR);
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
        ErrorMessage that = (ErrorMessage) o;
        return Objects.equals(game, that.game);
    }

    @Override
    public int hashCode() {
        return Objects.hash(super.hashCode(), game);
    }
}
