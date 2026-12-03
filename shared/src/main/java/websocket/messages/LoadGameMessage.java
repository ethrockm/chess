package websocket.messages;

import chess.ChessGame;
import java.util.Objects;

public class LoadGameMessage {
    public ChessGame game;

    public LoadGameMessage(ChessGame game){
        super();
        this.game = game;
    }

    @Override
    public boolean equals(Object o) {
        if (o == null || getClass() != o.getClass()) {
            return false;
        }
        LoadGameMessage that = (LoadGameMessage) o;
        return Objects.equals(game, that.game);
    }

    @Override
    public int hashCode() {
        return Objects.hashCode(game);
    }
}

