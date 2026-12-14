/*
    WaveOS build tool: turns CuckooChess's book.txt into the book.bin the engine reads.
    Each move is 16 bits: from | to << 6 | promotion << 12 | bad << 15; 0 ends a line.
    Licensed GPL-3.0-or-later, like the CuckooChess engine it works with.
*/

import chess.Move;
import chess.Piece;
import chess.Position;
import chess.TextIO;
import chess.UndoInfo;
import java.io.FileOutputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;

public class MakeBook {
    public static void main(String[] args) throws Exception {
        try (OutputStream out = new FileOutputStream(args[1])) {
            int lineNo = 0;
            for (String line : Files.readAllLines(Paths.get(args[0]), StandardCharsets.UTF_8)) {
                lineNo++;
                int hash = line.indexOf('#');
                if (hash >= 0) line = line.substring(0, hash);
                line = line.trim();
                if (line.isEmpty()) continue;
                Position pos = TextIO.readFEN(TextIO.startPosFEN);
                UndoInfo ui = new UndoInfo();
                for (String tok : line.split("\\s+")) {
                    boolean bad = tok.endsWith("?");
                    if (bad) tok = tok.substring(0, tok.length() - 1);
                    Move m = TextIO.stringToMove(pos, tok);
                    if (m == null) throw new IllegalArgumentException("book.txt line " + lineNo + ": bad move " + tok);
                    int v = m.from | m.to << 6 | prom(m.promoteTo) << 12 | (bad ? 1 << 15 : 0);
                    out.write(v >> 8);
                    out.write(v & 255);
                    pos.makeMove(m, ui);
                }
                out.write(0);
                out.write(0);
            }
        }
    }

    private static int prom(int p) {
        switch (Piece.makeWhite(p)) {
            case Piece.WQUEEN: return 1;
            case Piece.WROOK: return 2;
            case Piece.WBISHOP: return 3;
            case Piece.WKNIGHT: return 4;
            default: return 0;
        }
    }
}
