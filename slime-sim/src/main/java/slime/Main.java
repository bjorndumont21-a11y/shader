package slime;

import java.awt.BorderLayout;
import java.awt.GridLayout;
import javax.swing.BorderFactory;
import javax.swing.JButton;
import javax.swing.JCheckBox;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JPanel;
import javax.swing.JSlider;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import java.util.function.IntConsumer;

public final class Main {
    public static void main(String[] args) {
        SwingUtilities.invokeLater(Main::open);
    }

    private static JSlider slider(JPanel side, String name, int value, IntConsumer change) {
        JSlider s = new JSlider(0, 100, value);
        s.addChangeListener(e -> change.accept(s.getValue()));
        side.add(new JLabel(name));
        side.add(s);
        return s;
    }

    private static void open() {
        World world = new World();
        SimPanel sim = new SimPanel(world);
        JPanel side = new JPanel(new GridLayout(0, 1, 0, 4));
        side.setBorder(BorderFactory.createEmptyBorder(10, 10, 10, 10));

        JButton spawn = new JButton("Novo slime");
        spawn.addActionListener(e -> world.spawn(100 + world.random.nextInt(Math.max(1, sim.getWidth() - 200)), 90,
                35 + world.random.nextInt(35)));
        JButton clear = new JButton("Limpar tudo");
        clear.addActionListener(e -> {
            world.slimes.clear();
            world.goo.clear();
            world.held = null;
        });
        side.add(spawn);
        side.add(clear);
        slider(side, "Viscosidade (mole → grosso)", 35, v -> world.viscosity = v / 100.0);
        slider(side, "Elasticidade (quique)", 45, v -> world.elasticity = v / 100.0);

        JCheckBox zero = new JCheckBox("Gravidade zero");
        zero.addActionListener(e -> world.zeroGravity = zero.isSelected());
        JCheckBox hole = new JCheckBox("Buraco negro", true);
        hole.addActionListener(e -> world.blackHole = hole.isSelected());
        JCheckBox bars = new JCheckBox("Obstáculos", true);
        bars.addActionListener(e -> world.obstacles = bars.isSelected());
        side.add(zero);
        side.add(hole);
        side.add(bars);

        JFrame frame = new JFrame("Slime Sim");
        frame.setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        JPanel wrap = new JPanel(new BorderLayout());
        wrap.add(side, BorderLayout.NORTH);
        frame.add(sim, BorderLayout.CENTER);
        frame.add(wrap, BorderLayout.EAST);
        frame.pack();
        frame.setLocationRelativeTo(null);
        frame.setVisible(true);

        world.spawn(220, 150, 60);
        world.spawn(520, 120, 48);
        new Timer(16, e -> {
            world.step(1.0 / 60);
            sim.repaint();
        }).start();
    }
}
