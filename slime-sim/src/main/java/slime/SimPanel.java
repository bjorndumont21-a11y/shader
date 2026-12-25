package slime;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Dimension;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.RadialGradientPaint;
import java.awt.RenderingHints;
import java.awt.event.ComponentAdapter;
import java.awt.event.ComponentEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.awt.event.MouseWheelEvent;
import java.awt.geom.Path2D;
import javax.swing.JPanel;
import javax.swing.SwingUtilities;

final class SimPanel extends JPanel {
    private final World world;
    private Runnable onGravity = () -> {};

    SimPanel(World world) {
        this.world = world;
        setPreferredSize(new Dimension(1000, 700));
        setBackground(new Color(12, 10, 24));
        MouseAdapter mouse = new MouseAdapter() {
            @Override
            public void mousePressed(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) world.grab(e.getX(), e.getY());
                else if (SwingUtilities.isRightMouseButton(e)) world.cutOrMerge(e.getX(), e.getY());
                else world.explode(e.getX(), e.getY());
            }

            @Override
            public void mouseReleased(MouseEvent e) {
                if (SwingUtilities.isLeftMouseButton(e)) world.held = null;
            }

            @Override
            public void mouseMoved(MouseEvent e) {
                world.mouseX = e.getX();
                world.mouseY = e.getY();
            }

            @Override
            public void mouseDragged(MouseEvent e) {
                mouseMoved(e);
            }

            @Override
            public void mouseWheelMoved(MouseWheelEvent e) {
                world.gravity = Math.max(-2000, Math.min(3000, world.gravity - e.getPreciseWheelRotation() * 100));
                onGravity.run();
            }
        };
        addMouseListener(mouse);
        addMouseMotionListener(mouse);
        addMouseWheelListener(mouse);
        addComponentListener(new ComponentAdapter() {
            @Override
            public void componentResized(ComponentEvent e) {
                world.layout(getWidth(), getHeight());
            }
        });
    }

    void onGravityChange(Runnable r) {
        onGravity = r;
    }

    @Override
    protected void paintComponent(Graphics g) {
        super.paintComponent(g);
        Graphics2D g2 = (Graphics2D) g.create();
        draw(g2, world);
        g2.dispose();
    }

    private static Color alpha(Color c, int a) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.max(0, Math.min(255, a)));
    }

    static void draw(Graphics2D g, World w) {
        g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
        for (World.Goo goo : w.goo) {
            g.setColor(alpha(goo.color, (int) (goo.life * 28)));
            int s = (int) goo.size;
            g.fillOval((int) goo.x - s / 2, (int) goo.y - s / 2, s, goo.wall ? s * 3 / 2 : s * 2 / 3);
        }
        if (w.blackHole) {
            g.setPaint(new RadialGradientPaint((float) w.holeX, (float) w.holeY, 70,
                    new float[]{0f, 0.35f, 0.5f, 1f},
                    new Color[]{Color.BLACK, Color.BLACK, new Color(170, 80, 255, 200), new Color(80, 0, 160, 0)}));
            g.fillOval((int) w.holeX - 70, (int) w.holeY - 70, 140, 140);
        }
        if (w.obstacles) {
            g.setStroke(new BasicStroke((float) World.THICK * 1.4f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            for (World.Bar b : w.bars) {
                g.setColor(b.spin == 0 ? new Color(90, 100, 140) : new Color(230, 170, 60));
                g.drawLine((int) b.x1, (int) b.y1, (int) b.x2, (int) b.y2);
            }
        }
        for (Slime s : w.slimes) drawSlime(g, w, s);
        if (w.shockAge < 0.4) {
            int r = (int) (w.shockAge * 750);
            g.setStroke(new BasicStroke(4));
            g.setColor(new Color(255, 255, 255, (int) (255 * (1 - w.shockAge / 0.4))));
            g.drawOval((int) w.shockX - r, (int) w.shockY - r, r * 2, r * 2);
        }
        g.setColor(new Color(200, 200, 230));
        g.drawString("Esquerdo: arrastar  |  Direito: cortar / fundir  |  Meio: explodir  |  Roda: gravidade ("
                + (w.zeroGravity ? "zero" : String.valueOf((int) w.gravity)) + ")", 12, 20);
    }

    private static void drawSlime(Graphics2D g, World w, Slime s) {
        // Curva suave passando pelos pontos médios do contorno.
        Path2D path = new Path2D.Double();
        int n = Slime.N;
        path.moveTo((s.x[n - 1] + s.x[0]) / 2, (s.y[n - 1] + s.y[0]) / 2);
        for (int i = 0; i < n; i++) {
            int j = (i + 1) % n;
            path.quadTo(s.x[i], s.y[i], (s.x[i] + s.x[j]) / 2, (s.y[i] + s.y[j]) / 2);
        }
        path.closePath();
        double cx = s.cx(), cy = s.cy(), r = s.radius;

        g.setStroke(new BasicStroke(10, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setColor(alpha(s.color, 45)); // halo neon
        g.draw(path);
        g.setPaint(new RadialGradientPaint((float) cx, (float) cy, (float) (r * 1.3),
                new float[]{0f, 0.65f, 1f},
                new Color[]{new Color(255, 255, 255, 220), alpha(s.color, 170), alpha(s.color.darker(), 190)}));
        g.fill(path);
        g.setStroke(new BasicStroke(2.5f));
        g.setColor(alpha(s.color, 240));
        g.draw(path);

        double eye = r * 0.18, pupil = eye * 0.55;
        for (int side = -1; side <= 1; side += 2) {
            double ex = cx + side * r * 0.3, ey = cy - r * 0.15;
            g.setColor(Color.WHITE);
            g.fillOval((int) (ex - eye), (int) (ey - eye), (int) (eye * 2), (int) (eye * 2));
            double dx = w.mouseX - ex, dy = w.mouseY - ey, d = Math.max(1, Math.hypot(dx, dy));
            double look = Math.min(d, eye - pupil);
            g.setColor(new Color(20, 10, 30));
            g.fillOval((int) (ex + dx / d * look - pupil), (int) (ey + dy / d * look - pupil),
                    (int) (pupil * 2), (int) (pupil * 2));
        }
    }
}
