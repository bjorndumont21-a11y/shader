package aguareal.core;

/**
 * Líquido com volume finito: cada bloco guarda de 1 a 8 partes, e nenhuma parte é criada nem sumida.
 * Não depende do Minecraft, por isso dá para testar.
 */
public final class Flow {
    public static final int FULL = 8;
    /** Até onde o líquido procura um lugar mais baixo para ir. */
    private static final int LOOK = 5;
    private static final int[][] SIDES = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};

    public interface Space {
        /** Partes deste líquido no bloco (0 = vazio), ou -1 se o líquido não entra ali. */
        int amount(int x, int y, int z);

        void set(int x, int y, int z, int amount);
    }

    private Flow() {}

    /** Um passo do bloco. minDepth: espessura mínima para se espalhar (lava é mais grossa). */
    public static void step(Space s, int x, int y, int z, int minDepth, int start) {
        int amount = s.amount(x, y, z);
        if (amount <= 0) return;

        // 1. Cair.
        int below = s.amount(x, y - 1, z);
        if (below >= 0 && below < FULL) {
            int move = Math.min(amount, FULL - below);
            s.set(x, y - 1, z, below + move);
            amount -= move;
            s.set(x, y, z, amount);
            if (amount == 0) return;
        }

        // 2. Nivelar com os lados, uma parte de cada vez para o vizinho mais baixo.
        int[] side = new int[4];
        for (int i = 0; i < 4; i++) side[i] = s.amount(x + SIDES[i][0], y, z + SIDES[i][1]);
        int[] before = side.clone();
        int left = amount;
        while (left > minDepth) {
            int low = -1;
            for (int n = 0; n < 4; n++) {
                int i = (start + n) & 3;
                if (side[i] >= 0 && side[i] < left - 1 && (low < 0 || side[i] < side[low])) low = i;
            }
            if (low < 0) break;
            side[low]++;
            left--;
        }
        if (left != amount) {
            for (int i = 0; i < 4; i++) {
                if (side[i] != before[i]) s.set(x + SIDES[i][0], y, z + SIDES[i][1], side[i]);
            }
            s.set(x, y, z, left);
            return;
        }

        // 3. Diferença pequena: anda na direção de um ponto mais baixo (rampa longa ou buraco).
        for (int n = 0; n < 4; n++) {
            int i = (start + n) & 3;
            int dx = SIDES[i][0], dz = SIDES[i][1];
            for (int d = 1; d <= LOOK; d++) {
                int a = s.amount(x + dx * d, y, z + dz * d);
                if (a < 0 || a > amount) break;
                boolean hole = amount <= minDepth && a == 0;
                int under = hole ? s.amount(x + dx * d, y - 1, z + dz * d) : -1;
                boolean drop = under >= 0 && under < FULL;
                if (a <= amount - 2 || drop) {
                    int first = s.amount(x + dx, y, z + dz);
                    // Poça fina só anda inteira até a borda; o resto passa uma parte.
                    int move = drop ? amount : 1;
                    if (!drop && amount <= minDepth) break;
                    s.set(x + dx, y, z + dz, first + move);
                    s.set(x, y, z, amount - move);
                    return;
                }
            }
        }
    }
}
