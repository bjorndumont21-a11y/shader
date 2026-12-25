package slime;

import java.awt.Color;

/** Corpo macio: anel externo, anel interno e centro, ligados por molas, com pressão interna. */
final class Slime {
    static final int N = 28;
    static final int COUNT = N * 2 + 1;

    final double[] x = new double[COUNT], y = new double[COUNT], px = new double[COUNT], py = new double[COUNT];
    final int[] a = new int[N * 8], b = new int[N * 8];
    final double[] rest = new double[N * 8];
    final double radius, restArea;
    final Color color;

    Slime(double cx, double cy, double radius, Color color) {
        this.radius = radius;
        this.color = color;
        for (int i = 0; i < N; i++) {
            double t = Math.PI * 2 * i / N;
            set(i, cx + Math.cos(t) * radius, cy + Math.sin(t) * radius);
            set(N + i, cx + Math.cos(t) * radius * 0.55, cy + Math.sin(t) * radius * 0.55);
        }
        set(N * 2, cx, cy);
        int s = 0;
        for (int i = 0; i < N; i++) {
            int j = (i + 1) % N;
            s = spring(s, i, j);             // estrutural externa
            s = spring(s, N + i, N + j);     // estrutural interna
            s = spring(s, i, N + i);         // radial
            s = spring(s, N + i, N * 2);     // centro
            s = spring(s, i, N + j);         // cisalhamento
            s = spring(s, j, N + i);         // cisalhamento
            s = spring(s, i, (i + 2) % N);   // flexão
            s = spring(s, N + i, N + (i + 7) % N);
        }
        restArea = area();
    }

    private void set(int i, double vx, double vy) {
        x[i] = px[i] = vx;
        y[i] = py[i] = vy;
    }

    private int spring(int s, int i, int j) {
        a[s] = i;
        b[s] = j;
        rest[s] = Math.hypot(x[i] - x[j], y[i] - y[j]);
        return s + 1;
    }

    double area() {
        double sum = 0;
        for (int i = 0; i < N; i++) {
            int j = (i + 1) % N;
            sum += x[i] * y[j] - x[j] * y[i];
        }
        return sum / 2;
    }

    double cx() {
        double s = 0;
        for (int i = 0; i < N; i++) s += x[i];
        return s / N;
    }

    double cy() {
        double s = 0;
        for (int i = 0; i < N; i++) s += y[i];
        return s / N;
    }

    boolean contains(double qx, double qy) {
        boolean in = false;
        for (int i = 0, j = N - 1; i < N; j = i++) {
            if ((y[i] > qy) != (y[j] > qy) && qx < (x[j] - x[i]) * (qy - y[i]) / (y[j] - y[i]) + x[i]) in = !in;
        }
        return in;
    }

    /** Molas + pressão. stiffness vem do controle de viscosidade. */
    void solve(double stiffness) {
        for (int s = 0; s < a.length; s++) {
            int i = a[s], j = b[s];
            double dx = x[j] - x[i], dy = y[j] - y[i], d = Math.hypot(dx, dy);
            if (d < 1e-6) continue;
            double k = (d - rest[s]) / d * 0.5 * stiffness;
            x[i] += dx * k;
            y[i] += dy * k;
            x[j] -= dx * k;
            y[j] -= dy * k;
        }
        // Pressão: empurra o contorno na direção que restaura a área original.
        double[] gx = new double[N], gy = new double[N];
        double norm = 0;
        for (int i = 0; i < N; i++) {
            int prev = (i + N - 1) % N, next = (i + 1) % N;
            gx[i] = (y[next] - y[prev]) / 2;
            gy[i] = (x[prev] - x[next]) / 2;
            norm += gx[i] * gx[i] + gy[i] * gy[i];
        }
        if (norm < 1e-6) return;
        double lambda = (restArea - area()) / norm * 0.35;
        for (int i = 0; i < N; i++) {
            x[i] += gx[i] * lambda;
            y[i] += gy[i] * lambda;
        }
    }

    void push(int i, double vx, double vy) {
        px[i] -= vx;
        py[i] -= vy;
    }
}
