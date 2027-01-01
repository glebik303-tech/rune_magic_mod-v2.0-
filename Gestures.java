package com.runemagic;

import java.util.*;

/** Распознавание знака одним росчерком (упрощённый $1). Не зависит от Minecraft. */
public final class Gestures {
    private static final int N = 64;
    public static final double THRESHOLD = 0.27;

    // Точки x,y в квадрате 0..100 (y вниз). Порядок: как в Spells.
    public static final double[][] DEFAULTS = {
        // огонь: язык пламени с тремя зубцами
        {20,95, 10,60, 22,30, 35,55, 50,5, 65,55, 78,30, 90,60, 80,95, 20,95},
        // вода: капля
        {50,0, 66,28, 80,55, 82,70, 74,88, 60,97, 50,100, 40,97, 26,88, 18,70, 20,55, 34,28, 50,0},
        // земля: квадрат
        {0,0, 100,0, 100,100, 0,100, 0,0},
        // воздух: спираль
        {50,50, 58,45, 62,55, 52,65, 38,58, 35,42, 50,28, 70,32, 80,52, 70,75, 45,82, 22,70, 15,45, 28,18, 55,8, 85,18},
        // молния: зигзаг
        {70,0, 25,50, 70,50, 25,100},
        // лёд: пятиконечная звезда
        {20,95, 50,5, 80,95, 3,38, 97,38, 20,95},
        // свет: круг
        {50,0, 75,7, 93,25, 100,50, 93,75, 75,93, 50,100, 25,93, 7,75, 0,50, 7,25, 25,7, 50,0},
        // тьма: полумесяц
        {70,0, 40,8, 18,28, 10,50, 18,72, 40,92, 70,100, 52,80, 42,50, 52,20, 70,0}
    };

    public static double[][] normalize(double[] xy) { return normalize(xy, false); }

    /** stretch=true растягивает знак до квадрата: приплюснутые рисунки тоже засчитываются. */
    private static double[][] normalize(double[] xy, boolean stretch) {
        int n = xy.length / 2;
        if (n < 2) return null;
        if (stretch) xy = squared(xy);
        double len = 0;
        for (int i = 1; i < n; i++) len += Math.hypot(xy[2*i] - xy[2*i-2], xy[2*i+1] - xy[2*i-1]);
        if (len < 20) return null;
        double[][] out = new double[N][2];
        int seg = 1;
        double done = 0;
        for (int k = 0; k < N; k++) {
            double target = len * k / (N - 1), d;
            while (true) {
                d = Math.hypot(xy[2*seg] - xy[2*seg-2], xy[2*seg+1] - xy[2*seg-1]);
                if (done + d >= target || seg == n - 1) break;
                done += d; seg++;
            }
            double t = d == 0 ? 0 : Math.min(1, (target - done) / d);
            out[k][0] = xy[2*seg-2] + t * (xy[2*seg] - xy[2*seg-2]);
            out[k][1] = xy[2*seg-1] + t * (xy[2*seg+1] - xy[2*seg-1]);
        }
        double minX = 1e9, minY = 1e9, maxX = -1e9, maxY = -1e9, cx = 0, cy = 0;
        for (double[] p : out) {
            minX = Math.min(minX, p[0]); maxX = Math.max(maxX, p[0]);
            minY = Math.min(minY, p[1]); maxY = Math.max(maxY, p[1]);
            cx += p[0] / N; cy += p[1] / N;
        }
        double size = Math.max(maxX - minX, maxY - minY);
        if (size == 0) return null;
        // масштаб по разбросу точек не меняется от наклона рисунка (в отличие от рамки)
        double vx = 0, vy = 0;
        for (double[] p : out) { vx += (p[0] - cx) * (p[0] - cx) / N; vy += (p[1] - cy) * (p[1] - cy) / N; }
        double all = 2 * Math.sqrt(vx + vy);
        for (double[] p : out) {
            p[0] = (p[0] - cx) / all;
            p[1] = (p[1] - cy) / all;
        }
        return out;
    }

    // Дополнительные, более простые варианты: {номер стихии, точки...}
    static final double[][] ALTERNATIVES = {
        {2, 0,50, 100,50},                                                 // земля: горизонтальная черта
        {0, 50,0, 100,100, 0,100, 50,0},                                   // огонь: треугольник
        {1, 0,50, 12,28, 25,20, 38,28, 50,50, 62,72, 75,80, 88,72, 100,50}, // вода: волна
        {5, 0,0, 100,0, 0,100, 100,100, 0,0},                               // лёд: песочные часы
        {7, 0,0, 50,100, 100,0}                                             // тьма: галочка V
    };

    /** Растягивает рисунок до квадратной рамки ДО разметки точек. Линии не трогает. */
    private static double[] squared(double[] xy) {
        double x1 = 1e9, x2 = -1e9, y1 = 1e9, y2 = -1e9;
        for (int i = 0; i + 1 < xy.length; i += 2) {
            x1 = Math.min(x1, xy[i]); x2 = Math.max(x2, xy[i]);
            y1 = Math.min(y1, xy[i+1]); y2 = Math.max(y2, xy[i+1]);
        }
        double w = x2 - x1, h = y2 - y1, size = Math.max(w, h);
        if (Math.min(w, h) <= 0.35 * size) return xy;
        double[] out = xy.clone();
        for (int i = 0; i + 1 < out.length; i += 2) {
            out[i] = (xy[i] - x1) * size / w;
            out[i+1] = (xy[i+1] - y1) * size / h;
        }
        return out;
    }

    private static boolean closed(double[][] a) {
        return Math.hypot(a[0][0] - a[N-1][0], a[0][1] - a[N-1][1]) < 0.3;
    }

    /** Направление и (для замкнутых знаков) точка старта не важны. */
    private static double distance(double[][] a, double[][] b) {
        double best = 1e9;
        int shifts = closed(a) && closed(b) ? N : 1;
        for (int s = 0; s < shifts; s++)
            for (int dir = -1; dir <= 1; dir += 2) {
                double sum = 0;
                for (int i = 0; i < N && sum < best * N; i++) {
                    int j = shifts == 1 ? (dir == 1 ? i : N - 1 - i) : Math.floorMod(s + dir * i, N);
                    sum += Math.hypot(a[i][0] - b[j][0], a[i][1] - b[j][1]);
                }
                best = Math.min(best, sum / N);
            }
        return best;
    }

    private static double[][] turn(double[][] a, double angle, int mirror) {
        double[][] out = new double[N][2];
        double c = Math.cos(angle), s = Math.sin(angle);
        for (int i = 0; i < N; i++) {
            out[i][0] = mirror * (a[i][0] * c - a[i][1] * s);
            out[i][1] = a[i][0] * s + a[i][1] * c;
        }
        return out;
    }

    /** Доля описанного прямоугольника, занятая фигурой: квадрат ≈1, круг ≈0.8, треугольник ≈0.5. */
    private static double fill(double[][] a) {
        double area = 0, box = 1e9;
        for (int i = 0; i < N; i++)
            area += a[i][0] * a[(i + 1) % N][1] - a[(i + 1) % N][0] * a[i][1];
        for (int deg = 0; deg < 90; deg += 5) {
            double[][] t = turn(a, Math.toRadians(deg), 1);
            double x1 = 1e9, x2 = -1e9, y1 = 1e9, y2 = -1e9;
            for (double[] q : t) {
                x1 = Math.min(x1, q[0]); x2 = Math.max(x2, q[0]);
                y1 = Math.min(y1, q[1]); y2 = Math.max(y2, q[1]);
            }
            box = Math.min(box, (x2 - x1) * (y2 - y1));
        }
        return Math.abs(area) / 2 / box;
    }

    public record Match(int rune, int percent) {}

    /** custom — свои знаки игрока (могут содержать null). Наклон до 24° и зеркальность прощаются. */
    public static Match recognize(double[] stroke, double[][] custom) {
        if (normalize(stroke) == null) return new Match(-1, 0);
        // сначала выравниваем наклон, потом растягиваем: иначе прямоугольник превращается в ромб
        double[][][][] drawn = new double[7][2][][];
        for (int r = 0; r < 7; r++) {
            double c = Math.cos(Math.toRadians((r - 3) * 8)), n = Math.sin(Math.toRadians((r - 3) * 8));
            double[] turned = new double[stroke.length];
            for (int i = 0; i + 1 < stroke.length; i += 2) {
                turned[i] = stroke[i] * c - stroke[i+1] * n;
                turned[i+1] = stroke[i] * n + stroke[i+1] * c;
            }
            drawn[r][0] = normalize(turned, false);
            drawn[r][1] = normalize(turned, true);
        }
        double[][] drawnFill = new double[7][2];
        for (int r = 0; r < 7; r++)
            for (int m = 0; m < 2; m++) drawnFill[r][m] = fill(drawn[r][m]);
        List<double[]> templates = new ArrayList<>();
        for (int i = 0; i < DEFAULTS.length; i++) {
            templates.add(prefix(i, DEFAULTS[i]));
            if (i < custom.length && custom[i] != null) templates.add(prefix(i, custom[i]));
        }
        templates.addAll(Arrays.asList(ALTERNATIVES));
        int best = -1;
        double bestD = THRESHOLD;
        for (double[] t : templates) {
            double[] xy = Arrays.copyOfRange(t, 1, t.length);
            for (int mode = 0; mode < 2; mode++) {
                double[][] b = normalize(xy, mode == 1);
                if (b == null) continue;
                double templateFill = closed(b) ? fill(b) : -1;
                for (int r = 0; r < 7; r++) {
                    double[][] d0 = drawn[r][mode];
                    // различает похожие замкнутые знаки (квадрат, круг, капля)
                    double shape = templateFill >= 0 && closed(d0) ? 0.3 * Math.abs(templateFill - drawnFill[r][mode]) : 0;
                    for (int mirror = -1; mirror <= 1; mirror += 2) {
                        // небольшой штраф, чтобы точное совпадение было важнее
                        double d = distance(turn(d0, 0, mirror), b) + Math.abs(r - 3) * 0.005 + shape;
                        if (d < bestD) { bestD = d; best = (int) t[0]; }
                    }
                }
            }
        }
        return new Match(best, best < 0 ? 0 : (int) Math.max(1, 100 - bestD * 200));
    }

    private static double[] prefix(int id, double[] xy) {
        double[] t = new double[xy.length + 1];
        t[0] = id;
        System.arraycopy(xy, 0, t, 1, xy.length);
        return t;
    }
}
