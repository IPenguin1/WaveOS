/*
    WaveOS glue for the CuckooChess engine.
    Licensed GPL-3.0-or-later, like the rest of this package.
*/

package chess;

import java.util.List;

/** The few engine calls WaveOS needs, kept in this package so it can use the engine's package-private parts. */
public final class WaveBot {
    private static final TranspositionTable TT = new TranspositionTable(16);
    private static final Book BOOK = new Book(false);

    private WaveBot() {
    }

    /** Load the engine's tables and opening book ahead of time. */
    public static void warmUp() {
        try {
            Position start = TextIO.readFEN(TextIO.startPosFEN);
            play(start, new java.util.ArrayList<Position>(), 1000, 1); // opening book
            analyse(start, new java.util.ArrayList<Position>(), 1);     // search and evaluation tables
        } catch (ChessParseError e) {
            throw new IllegalStateException(e);
        }
    }

    public static MoveGen.MoveList legalMoves(Position pos) {
        MoveGen.MoveList moves = new MoveGen().pseudoLegalMoves(pos);
        MoveGen.removeIllegal(pos, moves);
        return moves;
    }

    public static int halfMoveClock(Position pos) {
        return pos.halfMoveClock;
    }

    /**
     * Pick a move to play. strength 0-1000 (1000 = full strength). Returns null if there are no legal moves.
     * history = every earlier position in the game, for repetition rules.
     */
    public static synchronized Move play(Position pos, List<Position> history, int strength, int timeMs) {
        MoveGen.MoveList moves = legalMoves(pos);
        if (moves.size == 0) return null;
        Move book = BOOK.getBookMove(pos);
        if (book != null) {
            for (int i = 0; i < moves.size; i++) if (moves.m[i].equals(book)) return moves.m[i];
        }
        Search sc = search(pos, history, moves);
        int maxNps = strength >= 1000 ? 0 : strength < 400 ? 10000 : 100000;
        sc.setStrength(strength, System.nanoTime(), maxNps);
        sc.timeLimit(timeMs, timeMs);
        return sc.iterativeDeepening(moves, 100, -1, false);
    }

    /** Best move with its score (centipawns for the side to move), at full strength. Null if no legal moves. */
    public static synchronized Move analyse(Position pos, List<Position> history, int timeMs) {
        MoveGen.MoveList moves = legalMoves(pos);
        if (moves.size == 0) return null;
        Search sc = search(pos, history, moves);
        sc.timeLimit(timeMs, timeMs);
        Move best = sc.iterativeDeepening(moves, 100, -1, false);
        return best == null ? null : new Move(best);
    }

    /** True if the move puts the moved piece where it can be taken at a loss: a sacrifice. */
    public static boolean isSacrifice(Position pos, Move m) {
        Search sc = new Search(new Position(pos), new long[1], 0, new TranspositionTable(4), new History());
        return sc.negSEE(m);
    }

    private static Search search(Position pos, List<Position> history, MoveGen.MoveList moves) {
        long[] hashes = new long[history.size() + 200];
        for (int i = 0; i < history.size(); i++) hashes[i] = history.get(i).zobristHash();
        TT.nextGeneration();
        Search sc = new Search(new Position(pos), hashes, history.size(), TT, new History());
        sc.scoreMoveList(moves, 0);
        return sc;
    }
}
