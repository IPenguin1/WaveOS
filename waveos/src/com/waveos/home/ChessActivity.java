package com.waveos.home;

import android.content.Context;
import android.content.SharedPreferences;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import chess.Move;
import chess.Piece;
import chess.Position;
import chess.Search;
import chess.TextIO;
import chess.UndoInfo;
import chess.WaveBot;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Random;

/**
 * Chess against a bot. Wheel picks a piece, middle chooses it, wheel picks a square, middle moves.
 * Top cancels / goes back, hold middle for the menu.
 */
public class ChessActivity extends WaveActivity {
    private static final int PICK_BOT = 0, PICK_COLOR = 1, PLAY = 2, MENU = 3, OVER = 4, REVIEWING = 5, REVIEW = 6;
    private static final int S = 45, BOARD = 8 * S; // the 360 px tall screen fits an 8 x 45 px board exactly
    private static final int LIGHT_SQ = 0xFFB7C0CC, DARK_SQ = 0xFF5B7290;
    private static final long ANIM_MS = 260;
    private static final String[] COLORS = {"White", "Random", "Black"};
    private static final String[] MENU_ITEMS = {"Keep playing", "Resign"};
    private static final String[] OVER_ITEMS = {"Game review", "New game"};

    // Finished review kept while WaveOS runs, so opening it again is instant.
    private static String reviewedGame;
    private static ChessGame.Review lastReview;
    private static Thread warm;

    private SharedPreferences prefs;
    private int state;
    private ChessGame game;
    private int pick; // highlighted row in lists and menus

    // Choosing a move
    private List<Move> legal = new ArrayList<Move>();
    private List<Integer> fromSquares = new ArrayList<Integer>();
    private List<Move> targets; // non-null while choosing where the picked piece goes
    private int sel;
    private float curX = -1, curY = -1; // cursor position on screen, glides to the selected square

    // Bot and review run on their own thread; token drops results from an old game or a closed screen.
    private int token;
    private boolean thinking;
    private int evalCp; // white's view, from the bot's last search
    private float reviewDone;
    private ChessGame.Review review;
    private boolean showBest;

    // Sliding pieces
    private final List<int[]> slides = new ArrayList<int[]>(); // {piece, from, to}
    private int fadePiece, fadeSq = -1;
    private long animStart;

    @Override
    protected void onCreate(Bundle s) {
        super.onCreate(s);
        prefs = getSharedPreferences("waveos", MODE_PRIVATE);
        if (warm == null) {
            // Loading the engine takes ~3 s the first time; do it while you pick a bot, not when the game starts.
            warm = new Thread(new Runnable() {
                public void run() {
                    android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                    WaveBot.warmUp();
                }
            }, "WaveOS chess warm-up");
            warm.start();
        }
        game = ChessGame.load(prefs.getString("chess.game", null));
        view = new Board(this);
        setContentView(view);
        if (game == null) {
            state = PICK_BOT;
            pick = Math.max(0, Math.min(ChessGame.BOT_NAMES.length - 1, prefs.getInt("chess.bot", 2)));
        } else if (game.result() != null) {
            state = OVER;
            pick = 0;
        } else {
            startTurn();
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (state == PLAY && !game.yourTurn() && !thinking) botMove();
        if (state == REVIEWING) startReview();
    }

    @Override
    protected void onPause() {
        super.onPause();
        token++; // stop listening to the bot or review; they restart on resume
        thinking = false;
    }

    private void save() {
        prefs.edit().putString("chess.game", game.save()).apply();
    }

    // ---- turns ----

    private void startTurn() {
        state = PLAY;
        targets = null;
        if (game.result() != null) {
            state = OVER;
            pick = 0;
            view.invalidate();
            return;
        }
        legal = game.legal();
        fromSquares.clear();
        for (Move m : legal) if (!fromSquares.contains(m.from)) fromSquares.add(m.from);
        sortByScreen(fromSquares);
        if (game.yourTurn()) {
            // Start on the piece nearest the last thing that moved, so the cursor doesn't jump across the board.
            sel = 0;
            if (!game.moves.isEmpty()) {
                int last = game.moves.get(game.moves.size() - 1).to;
                int bestD = 99;
                for (int i = 0; i < fromSquares.size(); i++) {
                    int d = dist(fromSquares.get(i), last);
                    if (d < bestD) {
                        bestD = d;
                        sel = i;
                    }
                }
            }
        } else if (!thinking) {
            botMove();
        }
        view.invalidate();
    }

    private void botMove() {
        thinking = true;
        final int t = ++token;
        final Position pos = new Position(game.pos());
        final List<Position> history = new ArrayList<Position>(game.history());
        final int strength = ChessGame.BOT_STRENGTH[game.bot], time = ChessGame.BOT_TIME[game.bot];
        final long started = SystemClock.uptimeMillis();
        new Thread(new Runnable() {
            public void run() {
                // Low priority: if the bot hogs the CPU, button presses arrive late and Solar treats taps as long presses.
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                final Move m = WaveBot.play(pos, history, strength, time);
                long wait = Math.max(0, 700 - (SystemClock.uptimeMillis() - started)); // feels less robotic
                handler.postDelayed(new Runnable() {
                    public void run() {
                        if (t != token || m == null) return;
                        thinking = false;
                        if (m.score != 0 && Math.abs(m.score) < Search.MATE0) evalCp = pos.whiteMove ? m.score : -m.score;
                        move(m);
                    }
                }, wait);
            }
        }, "WaveOS chess bot").start();
    }

    private void move(Move m) {
        Position before = game.pos();
        startSlide(before, m);
        game.play(m);
        save();
        startTurn();
    }

    private void startSlide(Position p, Move m) {
        slides.clear();
        int piece = p.getPiece(m.from);
        slides.add(new int[]{m.promoteTo != Piece.EMPTY ? m.promoteTo : piece, m.from, m.to});
        fadeSq = -1;
        if (p.getPiece(m.to) != Piece.EMPTY) {
            fadeSq = m.to;
            fadePiece = p.getPiece(m.to);
        } else if (Piece.makeWhite(piece) == Piece.WPAWN && Position.getX(m.from) != Position.getX(m.to)) {
            fadeSq = Position.getSquare(Position.getX(m.to), Position.getY(m.from)); // en passant
            fadePiece = p.getPiece(fadeSq);
        }
        if (Piece.makeWhite(piece) == Piece.WKING && Math.abs(m.to - m.from) == 2) { // castling: the rook slides too
            boolean kingSide = m.to > m.from;
            int rook = kingSide ? m.from + 3 : m.from - 4;
            slides.add(new int[]{p.getPiece(rook), rook, kingSide ? m.from + 1 : m.from - 1});
        }
        animStart = SystemClock.uptimeMillis();
    }

    // ---- input ----

    @Override
    void onWheel(int step) {
        switch (state) {
            case PICK_BOT:
                pick = clamp(pick + step, ChessGame.BOT_NAMES.length);
                break;
            case PICK_COLOR:
                pick = clamp(pick + step, COLORS.length);
                break;
            case MENU:
                pick = clamp(pick + step, MENU_ITEMS.length);
                break;
            case OVER:
                pick = clamp(pick + step, OVER_ITEMS.length);
                break;
            case REVIEW:
                pick = Math.max(-1, Math.min(game.moves.size() - 1, pick + step));
                showBest = false;
                break;
            case PLAY:
                if (!game.yourTurn()) return;
                int n = targets != null ? targets.size() : fromSquares.size();
                sel = ((sel + step) % n + n) % n;
                break;
            default:
                return;
        }
        view.invalidate();
    }

    @Override
    void onSelect() {
        switch (state) {
            case PICK_BOT:
                prefs.edit().putInt("chess.bot", pick).apply();
                state = PICK_COLOR;
                pick = 0;
                break;
            case PICK_COLOR:
                boolean white = pick == 0 || pick == 1 && new Random().nextBoolean();
                game = new ChessGame(prefs.getInt("chess.bot", 2), white);
                evalCp = 0;
                save();
                startTurn();
                break;
            case MENU:
                if (pick == 1) {
                    game.resigned = true;
                    save();
                    state = OVER;
                    pick = 0;
                } else {
                    state = PLAY;
                }
                break;
            case OVER:
                if (pick == 0 && !game.moves.isEmpty()) {
                    startReview();
                } else if (pick == 1) {
                    state = PICK_BOT;
                    pick = prefs.getInt("chess.bot", 2);
                } else {
                    say("No moves to review");
                }
                break;
            case REVIEW:
                if (pick >= 0 && hasBetter(pick)) showBest = !showBest;
                break;
            case PLAY:
                if (!game.yourTurn()) return;
                if (targets == null) {
                    int from = fromSquares.get(sel);
                    targets = new ArrayList<Move>();
                    for (Move m : legal) if (m.from == from) targets.add(m);
                    sortMovesByScreen(targets);
                    sel = 0;
                } else {
                    move(targets.get(sel));
                }
                break;
            default:
                return;
        }
        view.invalidate();
    }

    @Override
    void onHold() {
        if (state == PLAY && game.yourTurn()) {
            state = MENU;
            pick = 0;
            view.invalidate();
        }
    }

    @Override
    public void onBackPressed() {
        if (state == PLAY && targets != null) {
            int from = targets.get(sel).from;
            targets = null;
            sel = Math.max(0, fromSquares.indexOf(from));
        } else if (state == PICK_COLOR) {
            state = PICK_BOT;
            pick = prefs.getInt("chess.bot", 2);
        } else if (state == MENU) {
            state = PLAY;
        } else if (state == REVIEW || state == REVIEWING) {
            token++;
            state = OVER;
            pick = 0;
        } else {
            super.onBackPressed(); // leave Chess; the game is saved
            return;
        }
        view.invalidate();
    }

    // ---- review ----

    private void startReview() {
        final String key = game.save();
        if (key.equals(reviewedGame) && lastReview != null) {
            review = lastReview;
            state = REVIEW;
            pick = -1;
            view.invalidate();
            return;
        }
        state = REVIEWING;
        reviewDone = 0;
        final int t = ++token;
        final ChessGame g = game;
        new Thread(new Runnable() {
            public void run() {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_BACKGROUND);
                final ChessGame.Review r = g.review(350, new ChessGame.Progress() {
                    public boolean step(int done, int total) {
                        reviewDone = done / (float) total;
                        view.postInvalidate();
                        return t == token;
                    }
                });
                handler.post(new Runnable() {
                    public void run() {
                        if (r == null || t != token) return;
                        reviewedGame = key;
                        lastReview = r;
                        review = r;
                        state = REVIEW;
                        pick = -1;
                        showBest = false;
                        view.invalidate();
                    }
                });
            }
        }, "WaveOS chess review").start();
        view.invalidate();
    }

    /** Only point out a better move when the played one was worse than Best. */
    private boolean hasBetter(int i) {
        return review.kind[i] >= 2 && review.best[i] != null;
    }

    // ---- board helpers ----

    private int col(int sq) {
        return game.youWhite ? Position.getX(sq) : 7 - Position.getX(sq);
    }

    private int row(int sq) {
        return game.youWhite ? 7 - Position.getY(sq) : Position.getY(sq);
    }

    private int dist(int a, int b) {
        return Math.abs(col(a) - col(b)) + Math.abs(row(a) - row(b));
    }

    private void sortByScreen(List<Integer> squares) {
        Collections.sort(squares, new Comparator<Integer>() {
            public int compare(Integer a, Integer b) {
                return row(a) != row(b) ? row(a) - row(b) : col(a) - col(b);
            }
        });
    }

    private void sortMovesByScreen(List<Move> moves) {
        final int[] promoOrder = {0, 0, 1, 2, 3, 4, 0, 0, 1, 2, 3, 4, 0};
        Collections.sort(moves, new Comparator<Move>() {
            public int compare(Move a, Move b) {
                if (a.to != b.to) return row(a.to) != row(b.to) ? row(a.to) - row(b.to) : col(a.to) - col(b.to);
                return promoOrder[a.promoteTo] - promoOrder[b.promoteTo];
            }
        });
    }

    private static int clamp(int v, int n) {
        return Math.max(0, Math.min(n - 1, v));
    }

    // ---- drawing ----

    class Board extends View {
        private final Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG), line = Ui.stroke(), text = Ui.text();
        private final Paint plain = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final RectF r = new RectF();

        Board(Context c) {
            super(c);
            text.setAntiAlias(true);
        }

        @Override
        protected void onDraw(Canvas c) {
            int w = getWidth(), h = getHeight();
            c.drawColor(0xFF04070D);
            if (state == PICK_BOT) {
                drawBotList(c, w, h);
            } else if (state == PICK_COLOR) {
                drawColorPick(c, w, h);
            } else {
                boolean animating = drawGame(c, w, h);
                if (animating) postInvalidateOnAnimation();
            }
            if (message != null) toast(c, w, h, message);
        }

        // Returns true while something is still moving.
        private boolean drawGame(Canvas c, int w, int h) {
            boolean moving = false;
            Position p = game.pos();
            Move highlight = game.moves.isEmpty() ? null : game.moves.get(game.moves.size() - 1);
            int highlightColor = 0x66FFD60A;
            Move arrow = null;
            if (state == REVIEW && pick >= 0) {
                Move played = game.moves.get(pick);
                highlightColor = (ChessGame.KIND_COLORS[review.kind[pick]] & 0x00FFFFFF) | 0x99000000;
                if (showBest) {
                    p = new Position(game.positions.get(pick));
                    p.makeMove(review.best[pick], new UndoInfo());
                    highlight = review.best[pick];
                    highlightColor = 0x9934C759;
                } else {
                    p = game.positions.get(pick + 1);
                    highlight = played;
                    if (hasBetter(pick)) arrow = review.best[pick];
                }
            }

            // Squares
            for (int sq = 0; sq < 64; sq++) {
                int x = col(sq) * S, y = row(sq) * S;
                fill.setColor((Position.getX(sq) + Position.getY(sq)) % 2 == 0 ? DARK_SQ : LIGHT_SQ);
                c.drawRect(x, y, x + S, y + S, fill);
            }
            if (highlight != null) {
                fill.setColor(highlightColor);
                for (int sq : new int[]{highlight.from, highlight.to}) c.drawRect(col(sq) * S, row(sq) * S, col(sq) * S + S, row(sq) * S + S, fill);
            }
            if (state != REVIEW && game.inCheck()) {
                int k = p.getKingSq(p.whiteMove);
                fill.setColor(0xAAFA2D48);
                c.drawCircle(col(k) * S + S / 2f, row(k) * S + S / 2f, S * 0.48f, fill);
            }
            coordinates(c);

            // Choosing a move: the picked piece's square and dots where it can go
            boolean choosing = state == PLAY && game.yourTurn() && slides.isEmpty();
            int pickedFrom = -1;
            Move ghost = null;
            List<Move> dots = new ArrayList<Move>();
            if (choosing) {
                if (targets == null) {
                    pickedFrom = fromSquares.get(sel);
                    for (Move m : legal) if (m.from == pickedFrom) dots.add(m);
                } else {
                    pickedFrom = targets.get(0).from;
                    dots = targets;
                    ghost = targets.get(sel);
                    fill.setColor(0x8CFF9500);
                    c.drawRect(col(pickedFrom) * S, row(pickedFrom) * S, col(pickedFrom) * S + S, row(pickedFrom) * S + S, fill);
                }
                fill.setColor(targets == null ? 0x40000000 : 0x66000000);
                for (Move m : dots) {
                    float cx = col(m.to) * S + S / 2f, cy = row(m.to) * S + S / 2f;
                    if (p.getPiece(m.to) != Piece.EMPTY) {
                        line.setColor(fill.getColor());
                        line.setStrokeWidth(4);
                        c.drawCircle(cx, cy, S * 0.44f, line);
                    } else {
                        c.drawCircle(cx, cy, S * 0.13f, fill);
                    }
                }
            }

            // Pieces, with any move still sliding into place
            long now = SystemClock.uptimeMillis();
            float t = slides.isEmpty() || state == REVIEW ? 1 : Math.min(1, (now - animStart) / (float) ANIM_MS);
            float ease = 1 - (1 - t) * (1 - t) * (1 - t);
            for (int sq = 0; sq < 64; sq++) {
                int piece = p.getPiece(sq);
                if (piece == Piece.EMPTY) continue;
                if (t < 1 && sliding(sq)) continue;
                if (ghost != null && sq == ghost.from) plain.setAlpha(110);
                drawPiece(c, piece, col(sq) * S, row(sq) * S);
                plain.setAlpha(255);
            }
            if (t < 1) {
                if (fadeSq >= 0) {
                    plain.setAlpha((int) (255 * (1 - ease)));
                    drawPiece(c, fadePiece, col(fadeSq) * S, row(fadeSq) * S);
                    plain.setAlpha(255);
                }
                for (int[] s : slides) {
                    float x = col(s[1]) * S + (col(s[2]) - col(s[1])) * S * ease;
                    float y = row(s[1]) * S + (row(s[2]) - row(s[1])) * S * ease;
                    drawPiece(c, s[0], x, y);
                }
                moving = true;
            } else {
                slides.clear();
            }
            if (ghost != null) {
                plain.setAlpha(170);
                int piece = ghost.promoteTo != Piece.EMPTY ? ghost.promoteTo : p.getPiece(ghost.from);
                drawPiece(c, piece, col(ghost.to) * S, row(ghost.to) * S);
                plain.setAlpha(255);
            }

            // Cursor ring glides to the selected square
            if (choosing) {
                int target = ghost != null ? ghost.to : pickedFrom;
                float tx = col(target) * S, ty = row(target) * S;
                if (curX < 0) {
                    curX = tx;
                    curY = ty;
                }
                curX += (tx - curX) * 0.35f;
                curY += (ty - curY) * 0.35f;
                if (Math.abs(tx - curX) > 0.5f || Math.abs(ty - curY) > 0.5f) moving = true;
                else {
                    curX = tx;
                    curY = ty;
                }
                line.setColor(0xFFFFFFFF);
                line.setStrokeWidth(3);
                r.set(curX + 2, curY + 2, curX + S - 2, curY + S - 2);
                c.drawRoundRect(r, 6, 6, line);
            }

            if (arrow != null) drawArrow(c, arrow);

            panel(c, w, h);
            if (state == MENU) card(c, w, h, "Menu", MENU_ITEMS, null, 0xFFFFFFFF);
            if (state == OVER) {
                int o = game.outcome();
                card(c, w, h, game.result(), OVER_ITEMS, null, o > 0 ? 0xFF34C759 : o < 0 ? 0xFFFA2D48 : 0xFFFFFFFF);
            }
            if (state == REVIEW && pick < 0) summary(c, w, h);
            return moving;
        }

        private boolean sliding(int sq) {
            for (int[] s : slides) if (s[2] == sq) return true;
            return false;
        }

        private void drawPiece(Canvas c, int piece, float x, float y) {
            Bitmap b = Pieces.get(piece, S);
            c.drawBitmap(b, x, y, plain);
        }

        private void coordinates(Canvas c) {
            text.setTextSize(10);
            text.setTextAlign(Paint.Align.LEFT);
            for (int i = 0; i < 8; i++) {
                int file = game.youWhite ? i : 7 - i, rank = game.youWhite ? 7 - i : i;
                // Bottom-left square is always dark and top-left light, so labels take the other square color.
                text.setColor(i % 2 == 0 ? LIGHT_SQ : DARK_SQ);
                c.drawText(String.valueOf((char) ('a' + file)), i * S + S - 9, BOARD - 3, text);
                text.setColor(i % 2 == 0 ? DARK_SQ : LIGHT_SQ);
                c.drawText(String.valueOf(rank + 1), 2, i * S + 11, text);
            }
        }

        private void drawArrow(Canvas c, Move m) {
            float x1 = col(m.from) * S + S / 2f, y1 = row(m.from) * S + S / 2f;
            float x2 = col(m.to) * S + S / 2f, y2 = row(m.to) * S + S / 2f;
            double a = Math.atan2(y2 - y1, x2 - x1);
            float hx = x2 - (float) Math.cos(a) * 14, hy = y2 - (float) Math.sin(a) * 14;
            line.setColor(0xCC34C759);
            line.setStrokeWidth(8);
            c.drawLine(x1, y1, hx, hy, line);
            Path head = new Path();
            head.moveTo(x2, y2);
            head.lineTo(hx + (float) Math.cos(a + Math.PI / 2) * 11, hy + (float) Math.sin(a + Math.PI / 2) * 11);
            head.lineTo(hx + (float) Math.cos(a - Math.PI / 2) * 11, hy + (float) Math.sin(a - Math.PI / 2) * 11);
            head.close();
            fill.setColor(0xCC34C759);
            c.drawPath(head, fill);
        }

        /** Right side: who you're playing, how it's going, the last moves. */
        private void panel(Canvas c, int w, int h) {
            float x = BOARD + 10, pw = w - BOARD - 20;
            text.setTextAlign(Paint.Align.LEFT);
            if (state == REVIEWING) {
                text.setTextSize(16);
                text.setColor(0xFFFFFFFF);
                c.drawText("Reviewing…", x, 150, text);
                fill.setColor(0xFF3A3A3C);
                r.set(x, 166, x + pw, 174);
                c.drawRoundRect(r, 4, 4, fill);
                fill.setColor(0xFF0A84FF);
                r.set(x, 166, x + pw * reviewDone, 174);
                c.drawRoundRect(r, 4, 4, fill);
                text.setTextSize(12);
                text.setColor(Ui.GRAY);
                c.drawText(Math.round(reviewDone * 100) + "%", x, 196, text);
                return;
            }
            if (state == REVIEW) {
                reviewPanel(c, x, pw, h);
                return;
            }
            text.setTextSize(16);
            text.setColor(0xFFFFFFFF);
            c.drawText(Ui.fit(ChessGame.BOT_NAMES[game.bot], text, pw), x, 28, text);
            text.setTextSize(12);
            text.setColor(Ui.GRAY);
            c.drawText(Ui.fit(ChessGame.BOT_LEVELS[game.bot], text, pw), x, 45, text);

            // Your winning chances, from the bot's last search
            float you = ChessGame.win(game.youWhite ? evalCp : -evalCp) / 100f;
            fill.setColor(0xFF3A3A3C);
            r.set(x, 56, x + pw, 62);
            c.drawRoundRect(r, 3, 3, fill);
            fill.setColor(0xFFFFFFFF);
            r.set(x, 56, x + pw * you, 62);
            c.drawRoundRect(r, 3, 3, fill);

            // Last moves, one per line
            text.setTextSize(14);
            int n = game.san.size(), first = Math.max(0, n - 11);
            for (int i = first; i < n; i++) {
                String label = (i % 2 == 0 ? (i / 2 + 1) + ". " : "… ") + game.san.get(i);
                text.setColor(i == n - 1 ? 0xFFFFFFFF : Ui.GRAY);
                c.drawText(Ui.fit(label, text, pw), x, 88 + (i - first) * 21, text);
            }

            String status;
            int color = Ui.GRAY;
            if (state == OVER) status = "Game over";
            else if (thinking || !game.yourTurn()) status = "Thinking…";
            else if (game.inCheck()) {
                status = "Check!";
                color = 0xFFFA2D48;
            } else {
                status = targets == null ? "Pick a piece" : "Pick a square";
                color = 0xFFFFFFFF;
            }
            text.setTextSize(14);
            text.setColor(color);
            c.drawText(status, x, h - 16, text);
        }

        private void reviewPanel(Canvas c, float x, float pw, int h) {
            if (pick >= 0) {
                int kind = review.kind[pick];
                text.setTextSize(14);
                text.setColor(Ui.GRAY);
                boolean mine = game.positions.get(pick).whiteMove == game.youWhite;
                c.drawText(Ui.fit(mine ? "You" : ChessGame.BOT_NAMES[game.bot], text, pw), x, 26, text);
                text.setTextSize(18);
                text.setColor(0xFFFFFFFF);
                c.drawText((pick / 2 + 1) + (pick % 2 == 0 ? ". " : "… ") + game.san.get(pick), x, 50, text);
                text.setColor(ChessGame.KIND_COLORS[kind]);
                text.setTextSize(17);
                c.drawText(ChessGame.KINDS[kind], x, 76, text);
                Move best = review.best[pick];
                if (hasBetter(pick)) {
                    text.setTextSize(13);
                    text.setColor(0xFF34C759);
                    c.drawText(Ui.fit("Best: " + TextIO.moveToString(game.positions.get(pick), best, false), text, pw), x, 100, text);
                    text.setColor(Ui.GRAY);
                    text.setTextSize(11);
                    c.drawText(showBest ? "Middle: your move" : "Middle: show best", x, 118, text);
                }
            } else {
                text.setTextSize(16);
                text.setColor(0xFFFFFFFF);
                c.drawText("Review", x, 28, text);
            }

            // Your winning chances across the game; the dot is this move
            float gx = x, gy = h - 110, gw = pw, gh = 70;
            fill.setColor(0xFF1C1C1E);
            r.set(gx, gy, gx + gw, gy + gh);
            c.drawRoundRect(r, 8, 8, fill);
            int n = review.whiteWin.length;
            Path graph = new Path();
            for (int i = 0; i < n; i++) {
                float v = game.youWhite ? review.whiteWin[i] : 100 - review.whiteWin[i];
                float px = gx + 4 + (gw - 8) * i / Math.max(1, n - 1), py = gy + gh - 4 - (gh - 8) * v / 100;
                if (i == 0) graph.moveTo(px, py);
                else graph.lineTo(px, py);
            }
            line.setColor(0xFFFFFFFF);
            line.setStrokeWidth(2);
            c.drawPath(graph, line);
            if (pick >= 0) {
                int i = pick + 1;
                float v = game.youWhite ? review.whiteWin[i] : 100 - review.whiteWin[i];
                fill.setColor(ChessGame.KIND_COLORS[review.kind[pick]]);
                c.drawCircle(gx + 4 + (gw - 8) * i / Math.max(1, n - 1), gy + gh - 4 - (gh - 8) * v / 100, 4, fill);
            }
            text.setTextSize(11);
            text.setColor(Ui.GRAY);
            c.drawText("Wheel: moves", x, h - 18, text);
        }

        private void summary(Canvas c, int w, int h) {
            fill.setColor(0xF01C1C1E);
            r.set(20, 20, BOARD - 20, h - 20);
            c.drawRoundRect(r, 18, 18, fill);
            float x = 40;
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(15);
            text.setColor(Ui.GRAY);
            c.drawText("Your accuracy", x, 54, text);
            text.setTextSize(40);
            text.setColor(0xFFFFFFFF);
            c.drawText(Math.round(review.youAccuracy) + "%", x, 96, text);
            text.setTextSize(13);
            text.setColor(Ui.GRAY);
            c.drawText(ChessGame.BOT_NAMES[game.bot] + ": " + Math.round(review.botAccuracy) + "%", x + 150, 96, text);
            for (int k = 0; k < ChessGame.KINDS.length; k++) {
                float y = 134 + k * 28;
                fill.setColor(ChessGame.KIND_COLORS[k]);
                c.drawCircle(x + 6, y - 5, 6, fill);
                text.setTextSize(16);
                text.setColor(0xFFFFFFFF);
                c.drawText(ChessGame.KINDS[k], x + 22, y, text);
                text.setTextAlign(Paint.Align.RIGHT);
                text.setColor(ChessGame.KIND_COLORS[k]);
                c.drawText(String.valueOf(review.youCounts[k]), BOARD - 44, y, text);
                text.setTextAlign(Paint.Align.LEFT);
            }
            text.setTextSize(12);
            text.setColor(Ui.GRAY);
            c.drawText("Turn the wheel to go through your moves", x, h - 34, text);
        }

        /** A rounded card over the board with a title and choices. */
        private void card(Canvas c, int w, int h, String title, String[] items, String note, int titleColor) {
            float cw = 280, ch = 70 + items.length * 46, left = (BOARD - cw) / 2, top = (h - ch) / 2;
            fill.setColor(0xF21C1C1E);
            r.set(left, top, left + cw, top + ch);
            c.drawRoundRect(r, 20, 20, fill);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(20);
            text.setColor(titleColor);
            c.drawText(Ui.fit(title, text, cw - 24), left + cw / 2, top + 40, text);
            for (int i = 0; i < items.length; i++) {
                float y = top + 60 + i * 46;
                if (i == pick) {
                    fill.setColor(0xFF3A3A3C);
                    r.set(left + 14, y, left + cw - 14, y + 38);
                    c.drawRoundRect(r, 12, 12, fill);
                }
                text.setTextSize(17);
                text.setColor(i == pick ? 0xFFFFFFFF : Ui.GRAY);
                c.drawText(items[i], left + cw / 2, y + 25, text);
            }
            text.setTextAlign(Paint.Align.LEFT);
        }

        private void drawBotList(Canvas c, int w, int h) {
            Ui.background(c, w, h);
            Ui.status(c, getContext(), w, fill, line, text);
            text.setTextAlign(Paint.Align.LEFT);
            text.setTextSize(22);
            text.setColor(0xFFFFFFFF);
            c.drawText("Choose your opponent", 20, 62, text);
            int rowH = 62, top = 80, visible = 4;
            int first = Math.max(0, Math.min(pick - 1, ChessGame.BOT_NAMES.length - visible));
            for (int i = first; i < Math.min(first + visible, ChessGame.BOT_NAMES.length); i++) {
                float y = top + (i - first) * rowH;
                fill.setColor(i == pick ? 0xFF2C2C2E : Ui.CELL);
                r.set(16, y, w - 16, y + rowH - 8);
                c.drawRoundRect(r, 14, 14, fill);
                if (i == pick) {
                    line.setColor(0xFFFFFFFF);
                    line.setStrokeWidth(2);
                    c.drawRoundRect(r, 14, 14, line);
                }
                // Avatar: green for easy through red for hard
                float k = i / (float) (ChessGame.BOT_NAMES.length - 1);
                fill.setColor(blend(0xFF34C759, 0xFFFA2D48, k));
                c.drawCircle(50, y + (rowH - 8) / 2f, 18, fill);
                text.setTextAlign(Paint.Align.CENTER);
                text.setTextSize(16);
                text.setColor(0xFFFFFFFF);
                c.drawText(String.valueOf(i + 1), 50, y + (rowH - 8) / 2f + 6, text);
                text.setTextAlign(Paint.Align.LEFT);
                text.setTextSize(19);
                c.drawText(ChessGame.BOT_NAMES[i], 82, y + 24, text);
                text.setTextSize(14);
                text.setColor(Ui.GRAY);
                c.drawText(ChessGame.BOT_LEVELS[i], 82, y + 44, text);
            }
        }

        private void drawColorPick(Canvas c, int w, int h) {
            Ui.background(c, w, h);
            Ui.status(c, getContext(), w, fill, line, text);
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(22);
            text.setColor(0xFFFFFFFF);
            c.drawText("Play as", w / 2f, 72, text);
            text.setTextSize(15);
            text.setColor(Ui.GRAY);
            c.drawText("vs " + ChessGame.BOT_NAMES[prefs.getInt("chess.bot", 2)], w / 2f, 98, text);
            float bw = 128, gap = 16, left = (w - 3 * bw - 2 * gap) / 2;
            for (int i = 0; i < 3; i++) {
                float x = left + i * (bw + gap), y = 130;
                fill.setColor(i == pick ? 0xFF2C2C2E : Ui.CELL);
                r.set(x, y, x + bw, y + 150);
                c.drawRoundRect(r, 18, 18, fill);
                if (i == pick) {
                    line.setColor(0xFFFFFFFF);
                    line.setStrokeWidth(2);
                    c.drawRoundRect(r, 18, 18, line);
                }
                if (i == 1) {
                    Bitmap wk = Pieces.get(Piece.WKING, 64), bk = Pieces.get(Piece.BKING, 64);
                    c.save();
                    c.clipRect(x, y, x + bw / 2, y + 150);
                    c.drawBitmap(wk, x + bw / 2 - 32, y + 22, plain);
                    c.restore();
                    c.save();
                    c.clipRect(x + bw / 2, y, x + bw, y + 150);
                    c.drawBitmap(bk, x + bw / 2 - 32, y + 22, plain);
                    c.restore();
                } else {
                    c.drawBitmap(Pieces.get(i == 0 ? Piece.WKING : Piece.BKING, 64), x + bw / 2 - 32, y + 22, plain);
                }
                text.setTextSize(17);
                text.setColor(i == pick ? 0xFFFFFFFF : Ui.GRAY);
                c.drawText(COLORS[i], x + bw / 2, y + 124, text);
            }
        }

        private void toast(Canvas c, int w, int h, String m) {
            text.setTextAlign(Paint.Align.CENTER);
            text.setTextSize(16);
            float tw = text.measureText(m) / 2 + 16;
            fill.setColor(0xE0000000);
            r.set(w / 2f - tw, h - 48, w / 2f + tw, h - 14);
            c.drawRoundRect(r, 17, 17, fill);
            text.setColor(0xFFFFFFFF);
            c.drawText(m, w / 2f, h - 25, text);
        }
    }

    private static int blend(int a, int b, float k) {
        int r = (int) (((a >> 16) & 255) * (1 - k) + ((b >> 16) & 255) * k);
        int g = (int) (((a >> 8) & 255) * (1 - k) + ((b >> 8) & 255) * k);
        int bl = (int) ((a & 255) * (1 - k) + (b & 255) * k);
        return 0xFF000000 | r << 16 | g << 8 | bl;
    }
}
