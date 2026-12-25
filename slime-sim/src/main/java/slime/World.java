package slime;

import java.awt.Color;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Random;

/** Toda a simulação (sem interface). */
final class World {
    static final int SUBSTEPS = 4, ITERATIONS = 4, MAX_SLIMES = 24;
    static final double THICK = 9;

    /** Segmento sólido; se spin != 0, gira em torno do meio. */
    static final class Bar {
        double x1, y1, x2, y2, angle, length;
        final double cx, cy, spin;

        Bar(double cx, double cy, double length, double angle, double spin) {
            this.cx = cx;
            this.cy = cy;
            this.length = length;
            this.angle = angle;
            this.spin = spin;
            update(0);
        }

        void update(double dt) {
            angle += spin * dt;
            double dx = Math.cos(angle) * length / 2, dy = Math.sin(angle) * length / 2;
            x1 = cx - dx;
            y1 = cy - dy;
            x2 = cx + dx;
            y2 = cy + dy;
        }
    }

    static final class Goo {
        double x, y, life = 5;
        final double size;
        final boolean wall;
        final Color color;

        Goo(double x, double y, double size, boolean wall, Color color) {
            this.x = x;
            this.y = y;
            this.size = size;
            this.wall = wall;
            this.color = color;
        }
    }

    final List<Slime> slimes = new ArrayList<>();
    final List<Bar> bars = new ArrayList<>();
    final List<Goo> goo = new ArrayList<>();
    final Random random = new Random();

    int width = 1000, height = 700;
    double gravity = 1200, viscosity = 0.35, elasticity = 0.45;
    boolean zeroGravity, blackHole = true, obstacles = true;
    double holeX, holeY;

    Slime held;
    int heldPoint;
    double mouseX, mouseY, shockX, shockY, shockAge = 1;

    World() {
        layout(width, height);
    }

    void layout(int w, int h) {
        width = w;
        height = h;
        bars.clear();
        bars.add(new Bar(w * 0.17, h * 0.62, w * 0.28, 0.45, 0));   // rampa
        bars.add(new Bar(w * 0.55, h * 0.72, w * 0.20, 0, 0));      // plataforma
        bars.add(new Bar(w * 0.55, h * 0.40, w * 0.18, 0, 1.3));    // giratória
        holeX = w * 0.85;
        holeY = h * 0.3;
    }

    static Color neon(Random r) {
        return Color.getHSBColor(r.nextFloat(), 0.85f, 1f);
    }

    void spawn(double x, double y, double radius) {
        if (slimes.size() < MAX_SLIMES) slimes.add(new Slime(x, y, radius, neon(random)));
    }

    void step(double frame) {
        double dt = frame / SUBSTEPS;
        for (int s = 0; s < SUBSTEPS; s++) {
            if (obstacles) for (Bar bar : bars) bar.update(dt);
            for (Slime sl : slimes) integrate(sl, dt);
            for (int it = 0; it < ITERATIONS; it++) {
                for (Slime sl : slimes) sl.solve(1 - viscosity * 0.85);
                if (held != null) {
                    held.x[heldPoint] += (mouseX - held.x[heldPoint]) * 0.35;
                    held.y[heldPoint] += (mouseY - held.y[heldPoint]) * 0.35;
                }
                collideSlimes();
                for (Slime sl : slimes) collideWorld(sl);
            }
        }
        for (Iterator<Goo> it = goo.iterator(); it.hasNext(); ) {
            Goo g = it.next();
            g.life -= frame;
            if (g.wall) g.y = Math.min(height - g.size / 2, g.y + 14 * frame);
            if (g.life <= 0) it.remove();
        }
        shockAge += frame;
    }

    private void integrate(Slime sl, double dt) {
        double damping = 1 - (0.002 + viscosity * 0.012);
        double g = zeroGravity ? 0 : gravity;
        for (int i = 0; i < Slime.COUNT; i++) {
            double vx = (sl.x[i] - sl.px[i]) * damping, vy = (sl.y[i] - sl.py[i]) * damping;
            double speed = Math.hypot(vx, vy), max = 7;
            if (speed > max) {
                vx *= max / speed;
                vy *= max / speed;
            }
            sl.px[i] = sl.x[i];
            sl.py[i] = sl.y[i];
            double ax = 0, ay = g;
            if (blackHole) {
                double dx = holeX - sl.x[i], dy = holeY - sl.y[i], d = Math.hypot(dx, dy);
                if (d < 260 && d > 1) {
                    double pull = Math.min(5000, 2.2e7 / (d * d + 2000));
                    ax += dx / d * pull - dy / d * pull * 0.35; // suga girando
                    ay += dy / d * pull + dx / d * pull * 0.35;
                }
            }
            sl.x[i] += vx + ax * dt * dt;
            sl.y[i] += vy + ay * dt * dt;
        }
    }

    private void collideWorld(Slime sl) {
        for (int i = 0; i < Slime.COUNT; i++) {
            if (sl.x[i] < 0) bounce(sl, i, 0, sl.y[i], 1, 0, true);
            if (sl.x[i] > width) bounce(sl, i, width, sl.y[i], -1, 0, true);
            if (sl.y[i] < 0) bounce(sl, i, sl.x[i], 0, 0, 1, false);
            if (sl.y[i] > height) bounce(sl, i, sl.x[i], height, 0, -1, false);
            if (!obstacles) continue;
            for (Bar bar : bars) {
                double bx = bar.x2 - bar.x1, by = bar.y2 - bar.y1;
                double t = Math.max(0, Math.min(1, ((sl.x[i] - bar.x1) * bx + (sl.y[i] - bar.y1) * by) / (bx * bx + by * by)));
                double qx = bar.x1 + bx * t, qy = bar.y1 + by * t;
                double dx = sl.x[i] - qx, dy = sl.y[i] - qy, d = Math.hypot(dx, dy);
                if (d < THICK && d > 1e-6) {
                    bounce(sl, i, qx + dx / d * THICK, qy + dy / d * THICK, dx / d, dy / d, false);
                }
            }
        }
    }

    /** Coloca o ponto fora da parede, reflete a velocidade normal e aplica atrito. */
    private void bounce(Slime sl, int i, double nx0, double ny0, double nx, double ny, boolean wall) {
        double vx = sl.x[i] - sl.px[i], vy = sl.y[i] - sl.py[i];
        double vn = vx * nx + vy * ny;
        sl.x[i] = nx0;
        sl.y[i] = ny0;
        double tx = vx - vn * nx, ty = vy - vn * ny;
        double out = vn < 0 ? -vn * elasticity : vn;
        sl.px[i] = nx0 - (tx * 0.96 + nx * out);
        sl.py[i] = ny0 - (ty * 0.96 + ny * out);
        if (vn < -0.8 && goo.size() < 500 && random.nextInt(4) == 0) {
            goo.add(new Goo(nx0, ny0, 5 + random.nextDouble() * 9, wall, sl.color));
        }
    }

    /** Pontos de um slime que entraram em outro são empurrados para a borda. */
    private void collideSlimes() {
        for (Slime p : slimes) {
            for (Slime q : slimes) {
                if (p == q) continue;
                if (Math.hypot(p.cx() - q.cx(), p.cy() - q.cy()) > (p.radius + q.radius) * 2) continue;
                for (int i = 0; i < Slime.N; i++) {
                    if (!q.contains(p.x[i], p.y[i])) continue;
                    double best = Double.MAX_VALUE, bx = 0, by = 0, bt = 0;
                    int edge = 0;
                    for (int e = 0; e < Slime.N; e++) {
                        int f = (e + 1) % Slime.N;
                        double ex = q.x[f] - q.x[e], ey = q.y[f] - q.y[e], len = ex * ex + ey * ey;
                        double t = len < 1e-9 ? 0 : Math.max(0, Math.min(1, ((p.x[i] - q.x[e]) * ex + (p.y[i] - q.y[e]) * ey) / len));
                        double cx = q.x[e] + ex * t, cy = q.y[e] + ey * t;
                        double d = Math.hypot(p.x[i] - cx, p.y[i] - cy);
                        if (d < best) {
                            best = d;
                            bx = cx;
                            by = cy;
                            bt = t;
                            edge = e;
                        }
                    }
                    double mx = (bx - p.x[i]) * 0.5, my = (by - p.y[i]) * 0.5;
                    int f = (edge + 1) % Slime.N;
                    p.x[i] += mx;
                    p.y[i] += my;
                    q.x[edge] -= mx * (1 - bt);
                    q.y[edge] -= my * (1 - bt);
                    q.x[f] -= mx * bt;
                    q.y[f] -= my * bt;
                }
            }
        }
    }

    Slime at(double x, double y) {
        for (int i = slimes.size() - 1; i >= 0; i--) if (slimes.get(i).contains(x, y)) return slimes.get(i);
        return null;
    }

    boolean grab(double x, double y) {
        Slime s = at(x, y);
        if (s == null) return false;
        double best = Double.MAX_VALUE;
        for (int i = 0; i < Slime.COUNT; i++) {
            double d = Math.hypot(s.x[i] - x, s.y[i] - y);
            if (d < best) {
                best = d;
                heldPoint = i;
            }
        }
        held = s;
        mouseX = x;
        mouseY = y;
        return true;
    }

    /** Botão direito: se o slime encosta em outro, funde; senão, divide em dois. */
    void cutOrMerge(double x, double y) {
        Slime s = at(x, y);
        if (s == null) return;
        held = null;
        for (Slime o : slimes) {
            if (o != s && touching(s, o)) {
                double r = Math.min(150, Math.sqrt(s.radius * s.radius + o.radius * o.radius));
                double w = s.radius * s.radius, v = o.radius * o.radius;
                Slime merged = new Slime((s.cx() * w + o.cx() * v) / (w + v), (s.cy() * w + o.cy() * v) / (w + v), r, s.color);
                slimes.remove(s);
                slimes.remove(o);
                slimes.add(merged);
                return;
            }
        }
        double r = s.radius / Math.sqrt(2);
        if (r < 18 || slimes.size() >= MAX_SLIMES) return;
        for (int side = -1; side <= 1; side += 2) {
            Slime half = new Slime(s.cx() + side * (r + 6), s.cy(), r, s.color);
            for (int i = 0; i < Slime.COUNT; i++) half.push(i, side * 1.5, -0.5);
            slimes.add(half);
        }
        slimes.remove(s);
    }

    private static boolean touching(Slime a, Slime b) {
        for (int i = 0; i < Slime.N; i++) {
            for (int j = 0; j < Slime.N; j++) {
                if (Math.hypot(a.x[i] - b.x[j], a.y[i] - b.y[j]) < 9) return true;
            }
        }
        return false;
    }

    void explode(double x, double y) {
        shockX = x;
        shockY = y;
        shockAge = 0;
        for (Slime s : slimes) {
            for (int i = 0; i < Slime.COUNT; i++) {
                double dx = s.x[i] - x, dy = s.y[i] - y, d = Math.hypot(dx, dy);
                if (d < 300 && d > 1) {
                    double f = (1 - d / 300) * 6;
                    s.push(i, dx / d * f, dy / d * f);
                }
            }
        }
    }
}
