package com.waveos.home;

import chess.ChessParseError;
import chess.Move;
import chess.MoveGen;
import chess.Piece;
import chess.Position;
import chess.Search;
import chess.TextIO;
import chess.UndoInfo;
import chess.WaveBot;
import java.util.ArrayList;
import java.util.List;

/** One game against a bot: the moves so far, the rules for when it ends, saving, and the review. */
final class ChessGame {
    /** Bots you can play. Names are placeholders until we pick real ones. Strength 0-1000, think time in ms. */
    static final String[] BOT_NAMES = {"Bot 1", "Bot 2", "Bot 3", "Bot 4", "Bot 5", "Bot 6", "Bot 7", "Bot 8"};
    static final String[] BOT_LEVELS = {"Just learning", "Beginner", "Casual", "Club player", "Strong", "Expert", "Master", "Full power"};
    static final int[] BOT_STRENGTH = {30, 75, 300, 400, 500, 600, 750, 1000};
    static final int[] BOT_TIME = {400, 500, 700, 900, 1200, 1600, 2200, 3000};

    final int bot;
    final boolean youWhite;
    final List<Move> moves = new ArrayList<Move>();
    final List<String> san = new ArrayList<String>();
    /** positions.get(i) is the board before move i; the last one is the board now. */
    final List<Position> positions = new ArrayList<Position>();
    boolean resigned;

    ChessGame(int bot, boolean youWhite) {
        this.bot = bot;
        this.youWhite = youWhite;
        try {
            positions.add(TextIO.readFEN(TextIO.startPosFEN));
        } catch (ChessParseError e) {
            throw new IllegalStateException(e);
        }
    }

    Position pos() {
        return positions.get(positions.size() - 1);
    }

    boolean yourTurn() {
        return pos().whiteMove == youWhite && result() == null;
    }

    List<Move> legal() {
        MoveGen.MoveList l = WaveBot.legalMoves(pos());
        List<Move> out = new ArrayList<Move>();
        for (int i = 0; i < l.size; i++) out.add(new Move(l.m[i]));
        return out;
    }

    void play(Move m) {
        Position p = new Position(pos());
        san.add(TextIO.moveToString(p, m, false));
        p.makeMove(m, new UndoInfo());
        moves.add(m);
        positions.add(p);
    }

    /** Positions before now, for the engine's repetition rule. */
    List<Position> history() {
        return positions.subList(0, positions.size() - 1);
    }

    boolean inCheck() {
        return MoveGen.inCheck(pos());
    }

    /** Null while the game is on; otherwise why it ended. */
    String result() {
        if (resigned) return "You resigned";
        Position p = pos();
        if (WaveBot.legalMoves(p).size == 0) {
            if (!MoveGen.inCheck(p)) return "Stalemate";
            return p.whiteMove == youWhite ? "Checkmate. You lost" : "Checkmate. You won!";
        }
        if (WaveBot.halfMoveClock(p) >= 100) return "Draw by 50 moves";
        int same = 0;
        for (Position q : positions) if (q.drawRuleEquals(p)) same++;
        if (same >= 3) return "Draw by repetition";
        if (onlyKingsAndOneMinor(p)) return "Draw. Not enough pieces";
        return null;
    }

    /** 1 = you won, 0 = draw, -1 = you lost, for the end screen color. */
    int outcome() {
        String r = result();
        if (r == null || r.startsWith("Draw") || r.equals("Stalemate")) return 0;
        return r.endsWith("won!") ? 1 : -1;
    }

    private static boolean onlyKingsAndOneMinor(Position p) {
        int minors = 0;
        for (int sq = 0; sq < 64; sq++) {
            int t = Piece.makeWhite(p.getPiece(sq));
            if (t == Piece.WQUEEN || t == Piece.WROOK || t == Piece.WPAWN) return false;
            if (t == Piece.WBISHOP || t == Piece.WKNIGHT) minors++;
        }
        return minors <= 1;
    }

    // ---- saving: "bot|w or b|resigned 0/1|e2e4 e7e5 ..." ----

    String save() {
        StringBuilder sb = new StringBuilder();
        sb.append(bot).append('|').append(youWhite ? 'w' : 'b').append('|').append(resigned ? 1 : 0).append('|');
        for (Move m : moves) sb.append(TextIO.moveToUCIString(m)).append(' ');
        return sb.toString().trim();
    }

    /** Null if the saved text is missing or broken. */
    static ChessGame load(String s) {
        if (s == null) return null;
        String[] f = s.split("\\|", -1);
        if (f.length != 4) return null;
        try {
            int bot = Integer.parseInt(f[0]);
            if (bot < 0 || bot >= BOT_NAMES.length) return null;
            ChessGame g = new ChessGame(bot, f[1].equals("w"));
            for (String u : f[3].trim().split(" ")) {
                if (u.isEmpty()) continue;
                Move want = TextIO.uciStringToMove(u);
                Move found = null;
                for (Move m : g.legal()) if (m.equals(want)) found = m;
                if (found == null) return null;
                g.play(found);
            }
            g.resigned = f[2].equals("1");
            return g;
        } catch (NumberFormatException e) {
            return null;
        }
    }

    // ---- review ----

    static final String[] KINDS = {"Brilliant", "Best", "Good", "Inaccuracy", "Mistake", "Blunder"};
    static final int[] KIND_COLORS = {0xFF0FB5AE, 0xFF34C759, 0xFF8BC34A, 0xFFFFD60A, 0xFFFF9500, 0xFFFA2D48};

    /** What the engine thought of each move. */
    static final class Review {
        Move[] best;        // best move in the position before move i (null at the end)
        float[] whiteWin;   // white's chance of winning (0-100) before move i; last entry is the final position
        int[] kind;         // index into KINDS for move i
        float youAccuracy, botAccuracy;
        int[] youCounts = new int[KINDS.length];
    }

    interface Progress {
        /** Return false to stop early. */
        boolean step(int done, int total);
    }

    /** Slow: thinks about every position. Run off the main thread. Null if stopped. */
    Review review(int msPerPosition, Progress progress) {
        int n = moves.size();
        Review r = new Review();
        r.best = new Move[n + 1];
        r.whiteWin = new float[n + 1];
        r.kind = new int[n];
        for (int i = 0; i <= n; i++) {
            if (!progress.step(i, n + 1)) return null;
            Position p = positions.get(i);
            Move best = WaveBot.analyse(p, positions.subList(0, i), msPerPosition);
            int score; // for the side to move
            if (best == null) score = MoveGen.inCheck(p) ? -Search.MATE0 : 0;
            else score = best.score;
            r.best[i] = best;
            r.whiteWin[i] = win(p.whiteMove ? score : -score);
        }
        float youSum = 0, botSum = 0;
        int youN = 0, botN = 0;
        for (int i = 0; i < n; i++) {
            Position p = positions.get(i);
            boolean white = p.whiteMove;
            float before = white ? r.whiteWin[i] : 100 - r.whiteWin[i];
            float after = white ? r.whiteWin[i + 1] : 100 - r.whiteWin[i + 1];
            float loss = Math.max(0, before - after);
            Move m = moves.get(i);
            int kind;
            if (m.equals(r.best[i]) || loss < 1) {
                boolean sac = Piece.makeWhite(p.getPiece(m.from)) != Piece.WPAWN && WaveBot.isSacrifice(p, m);
                kind = sac && after >= 50 && before < 90 ? 0 : 1;
            } else if (loss < 5) kind = 2;
            else if (loss < 10) kind = 3;
            else if (loss < 20) kind = 4;
            else kind = 5;
            r.kind[i] = kind;
            // Accuracy formula from Lichess: 100% for no loss, falling fast as the loss grows.
            float acc = (float) Math.max(0, Math.min(100, 103.1668 * Math.exp(-0.04354 * loss) - 3.1669));
            if (white == youWhite) {
                youSum += acc;
                youN++;
                r.youCounts[kind]++;
            } else {
                botSum += acc;
                botN++;
            }
        }
        r.youAccuracy = youN == 0 ? 0 : youSum / youN;
        r.botAccuracy = botN == 0 ? 0 : botSum / botN;
        return r;
    }

    /** Centipawns (white's view) to white's chance of winning, 0-100. Same curve Lichess uses. */
    static float win(int cp) {
        cp = Math.max(-1500, Math.min(1500, cp));
        return (float) (50 + 50 * (2 / (1 + Math.exp(-0.00368208 * cp)) - 1));
    }
}
