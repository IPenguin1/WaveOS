package com.waveos.home;

import chess.Move;
import chess.Position;
import chess.WaveBot;
import java.util.ArrayList;

/** Desktop self-check for the chess logic: run with  bash test/chess-check.sh  */
public class ChessGameCheck {
    public static void main(String[] args) {
        // Fool's mate: black wins in 2.
        ChessGame g = new ChessGame(0, true);
        for (String u : new String[]{"f2f3", "e7e5", "g2g4", "d8h4"}) play(g, u);
        check("Checkmate. You lost".equals(g.result()), "fool's mate is checkmate, got " + g.result());
        check(g.san.get(3).equals("Qh4#") || g.san.get(3).equals("Qh4+"), "SAN of mating move, got " + g.san.get(3));

        // Save and load give back the same game.
        ChessGame back = ChessGame.load(g.save());
        check(back != null && back.save().equals(g.save()), "save/load round trip");
        check(ChessGame.load("junk") == null && ChessGame.load("0|w|0|e2e5") == null, "broken saves are refused");

        // Bots finish a short game without errors, and every bot move is legal.
        ChessGame b = new ChessGame(2, true);
        for (int i = 0; i < 40 && b.result() == null; i++) {
            Move m = WaveBot.play(b.pos(), new ArrayList<Position>(b.history()), i % 2 == 0 ? 300 : 1000, 100);
            check(b.legal().contains(m), "bot move is legal");
            b.play(m);
        }
        check(ChessGame.load(b.save()) != null, "bot game reloads");

        // Review: one class per move, sane accuracy.
        ChessGame.Review r = b.review(50, new ChessGame.Progress() {
            public boolean step(int done, int total) {
                return true;
            }
        });
        check(r.kind.length == b.moves.size(), "a class for every move");
        check(r.youAccuracy >= 0 && r.youAccuracy <= 100, "accuracy in range: " + r.youAccuracy);
        int sum = 0;
        for (int k : r.youCounts) sum += k;
        check(sum == (b.moves.size() + 1) / 2, "your moves counted once each");

        // Stalemate is a draw, not a win.
        check(ChessGame.win(0) > 49.9f && ChessGame.win(0) < 50.1f, "even position is 50%");
        System.out.println("ChessGameCheck OK. Bot game: " + b.save().split("\\|")[3]);
        System.out.println("Your accuracy " + r.youAccuracy + ", bot " + r.botAccuracy);
    }

    private static void play(ChessGame g, String uci) {
        for (Move m : g.legal()) {
            if (chess.TextIO.moveToUCIString(m).equals(uci)) {
                g.play(m);
                return;
            }
        }
        throw new AssertionError("illegal test move " + uci);
    }

    private static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }
}
