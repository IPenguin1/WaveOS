package com.waveos.home;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.util.SparseArray;
import chess.Piece;

/** Chess pieces drawn as simple flat shapes (the player has no font with chess symbols). */
final class Pieces {
    private static final int LIGHT = 0xFFF5F5F7, DARK = 0xFF1C1C1E;
    private static final SparseArray<Bitmap> CACHE = new SparseArray<Bitmap>();

    private Pieces() {
    }

    /** Piece image of the given size, drawn once and reused. */
    static Bitmap get(int piece, int size) {
        int key = size * Piece.nPieceTypes + piece;
        Bitmap b = CACHE.get(key);
        if (b == null) {
            b = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888);
            Canvas c = new Canvas(b);
            c.scale(size / 100f, size / 100f);
            draw(c, piece);
            CACHE.put(key, b);
        }
        return b;
    }

    private static void draw(Canvas c, int piece) {
        boolean white = Piece.isWhite(piece);
        Paint fill = new Paint(Paint.ANTI_ALIAS_FLAG);
        fill.setColor(white ? LIGHT : DARK);
        Paint edge = new Paint(Paint.ANTI_ALIAS_FLAG);
        edge.setStyle(Paint.Style.STROKE);
        edge.setStrokeWidth(4);
        edge.setStrokeJoin(Paint.Join.ROUND);
        edge.setStrokeCap(Paint.Cap.ROUND);
        edge.setColor(white ? DARK : LIGHT);
        Paint shadow = new Paint(Paint.ANTI_ALIAS_FLAG);
        shadow.setColor(0x33000000);
        c.drawOval(new RectF(20, 84, 80, 96), shadow);

        Path p = new Path();
        switch (Piece.makeWhite(piece)) {
            case Piece.WPAWN:
                p.addCircle(50, 32, 13, Path.Direction.CW);
                shape(c, p, fill, edge);
                p = poly(40, 46, 60, 46, 66, 76, 34, 76);
                shape(c, p, fill, edge);
                shape(c, round(28, 74, 72, 86), fill, edge);
                break;
            case Piece.WROOK:
                shape(c, poly(32, 40, 68, 40, 70, 78, 30, 78), fill, edge);
                shape(c, poly(25, 20, 36, 20, 36, 28, 44, 28, 44, 20, 56, 20, 56, 28, 64, 28, 64, 20, 75, 20, 75, 40, 25, 40), fill, edge);
                shape(c, round(22, 76, 78, 88), fill, edge);
                break;
            case Piece.WBISHOP:
                p.moveTo(34, 76);
                p.cubicTo(24, 56, 38, 34, 50, 22);
                p.cubicTo(62, 34, 76, 56, 66, 76);
                p.close();
                shape(c, p, fill, edge);
                p = new Path();
                p.addCircle(50, 16, 6, Path.Direction.CW);
                shape(c, p, fill, edge);
                c.drawLine(56, 36, 47, 50, edge);
                shape(c, round(24, 74, 76, 86), fill, edge);
                break;
            case Piece.WKNIGHT:
                shape(c, poly(34, 78, 40, 62, 31, 57, 23, 51, 21, 42, 30, 31, 40, 22, 44, 11, 50, 19, 62, 21, 72, 33, 77, 52, 74, 78), fill, edge);
                Paint eye = new Paint(Paint.ANTI_ALIAS_FLAG);
                eye.setColor(edge.getColor());
                c.drawCircle(39, 35, 3.5f, eye);
                shape(c, round(24, 76, 78, 88), fill, edge);
                break;
            case Piece.WQUEEN:
                shape(c, poly(31, 76, 22, 30, 32, 52, 37, 24, 44, 50, 50, 18, 56, 50, 63, 24, 68, 52, 78, 30, 69, 76), fill, edge);
                for (float[] t : new float[][]{{22, 28}, {37, 22}, {50, 15}, {63, 22}, {78, 28}}) {
                    Path ball = new Path();
                    ball.addCircle(t[0], t[1], 5, Path.Direction.CW);
                    shape(c, ball, fill, edge);
                }
                shape(c, round(24, 74, 76, 86), fill, edge);
                break;
            case Piece.WKING:
                p.moveTo(32, 76);
                p.lineTo(25, 44);
                p.quadTo(50, 30, 75, 44);
                p.lineTo(68, 76);
                p.close();
                shape(c, p, fill, edge);
                shape(c, poly(46, 8, 54, 8, 54, 14, 61, 14, 61, 22, 54, 22, 54, 37, 46, 37, 46, 22, 39, 22, 39, 14, 46, 14), fill, edge);
                c.drawLine(31, 62, 69, 62, edge);
                shape(c, round(24, 74, 76, 86), fill, edge);
                break;
            default:
                break;
        }
    }

    private static void shape(Canvas c, Path p, Paint fill, Paint edge) {
        c.drawPath(p, fill);
        c.drawPath(p, edge);
    }

    private static Path poly(float... xy) {
        Path p = new Path();
        p.moveTo(xy[0], xy[1]);
        for (int i = 2; i < xy.length; i += 2) p.lineTo(xy[i], xy[i + 1]);
        p.close();
        return p;
    }

    private static Path round(float l, float t, float r, float b) {
        Path p = new Path();
        p.addRoundRect(new RectF(l, t, r, b), 4, 4, Path.Direction.CW);
        return p;
    }
}
