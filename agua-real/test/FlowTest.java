import aguareal.core.Flow;
import java.util.*;

public class FlowTest {
    static int failures;

    /** Caixa de 17x12x17 com paredes; "walls" são blocos sólidos a mais. */
    static class Box implements Flow.Space {
        final Map<String, Integer> water = new HashMap<>();
        final Set<String> walls = new HashSet<>();
        final LinkedHashSet<List<Integer>> pending = new LinkedHashSet<>();
        final int size;

        Box(int size) { this.size = size; }

        public int amount(int x, int y, int z) {
            if (x < 0 || z < 0 || x >= size || z >= size || y < 0 || walls.contains(x + "," + y + "," + z)) return -1;
            return water.getOrDefault(x + "," + y + "," + z, 0);
        }

        public void set(int x, int y, int z, int a) {
            if (a < 0 || a > 8) throw new IllegalStateException("quantidade " + a);
            if (a == 0) water.remove(x + "," + y + "," + z); else water.put(x + "," + y + "," + z, a);
            wake(x, y, z);
        }

        void wake(int x, int y, int z) {
            int[][] d = {{0, 0, 0}, {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, 0, 1}, {0, 0, -1}};
            for (int[] o : d) pending.add(List.of(x + o[0], y + o[1], z + o[2]));
        }

        /** Roda até parar; devolve o número de rodadas, ou -1 se nunca parar. */
        int settle(int min) {
            Random r = new Random(1);
            for (int round = 1; round <= 2000; round++) {
                List<List<Integer>> now = new ArrayList<>(pending);
                pending.clear();
                if (now.isEmpty()) return round;
                for (List<Integer> p : now) Flow.step(this, p.get(0), p.get(1), p.get(2), min, r.nextInt(4));
            }
            return -1;
        }

        int total() { return water.values().stream().mapToInt(Integer::intValue).sum(); }

        int max() { return water.values().stream().mapToInt(Integer::intValue).max().orElse(0); }
    }

    static void check(boolean ok, String name) {
        System.out.println((ok ? "OK    " : "FALHA ") + name);
        if (!ok) failures++;
    }

    public static void main(String[] args) {
        Box b = new Box(17);
        b.set(8, 5, 8, 8);
        int t = b.settle(1);
        check(t > 0, "um balde para de se mexer (rodadas: " + t + ")");
        check(b.total() == 8, "volume conservado: " + b.total());
        check(b.max() == 1, "balde no chao vira lamina fina: " + b.max());

        b = new Box(4);
        for (int y = 0; y < 8; y++) b.set(0, y, 0, 8);
        t = b.settle(1);
        check(t > 0 && b.total() == 64, "coluna desaba e conserva: " + b.total() + " (rodadas: " + t + ")");
        check(b.water.keySet().stream().allMatch(k -> k.split(",")[1].equals("0")) && b.max() <= 5,
                "piscina fica quase plana: max " + b.max());

        b = new Box(9);
        for (int x = 0; x < 9; x++) for (int z = 0; z < 9; z++) b.walls.add(x + ",1," + z);
        b.walls.remove("7,1,4");
        b.set(4, 2, 4, 8);
        t = b.settle(1);
        check(t > 0 && b.total() == 8 && b.amount(7, 0, 4) + b.amount(7, 1, 4) > 0, "agua acha o buraco (rodadas: " + t + ")");

        b = new Box(17);
        b.set(8, 0, 8, 8);
        t = b.settle(2);
        check(t > 0 && b.total() == 8 && b.water.size() <= 5, "lava fica grossa: " + b.water.size() + " blocos");

        System.out.println(failures == 0 ? "TUDO PASSOU" : failures + " FALHAS");
        if (failures != 0) System.exit(1);
    }
}
