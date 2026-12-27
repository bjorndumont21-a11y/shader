import com.pixelphysics.core.*;
import java.util.*;

public class CoreTest {
    static int failures = 0;

    static void check(boolean ok, String name) {
        System.out.println((ok ? "OK    " : "FALHA ") + name);
        if (!ok) failures++;
    }

    static int settle(VoxelGrid g, int max) {
        for (int t = 1; t <= max; t++) {
            g.tick(t);
            if (!g.hasAwakeCells()) return t;
        }
        return -1;
    }

    public static void main(String[] args) {
        // Piscina 2x2 fechada: um balde cai de 3 blocos de altura.
        VoxelGrid g = new VoxelGrid();
        g.solid = (x, y, z) -> y < 0 || x < 0 || x > 1 || z < 0 || z > 1;
        check(g.pour(0, 3, 0, Mat.WATER, 4096), "despejar balde");
        int t = settle(g, 2000);
        check(g.total(Mat.WATER) == 4096, "volume da agua conservado: " + g.total(Mat.WATER));
        check(t > 0, "agua para de simular (ticks: " + t + ")");
        int high = 0;
        for (VoxelGrid.Cell c : g.cells.values())
            for (int i = 0; i < 4096; i++) if (c.v[i] != 0) high = Math.max(high, c.y * 16 + (i >> 8));
        check(high <= 6, "piscina 32x32 enche ~4 camadas (topo: " + high + ")");

        // Areia forma monte inclinado.
        g = new VoxelGrid();
        g.solid = (x, y, z) -> y < 0;
        g.pour(0, 1, 0, Mat.SAND, 4096);
        t = settle(g, 2000);
        check(g.total(Mat.SAND) == 4096 && t > 0, "areia conserva volume e assenta (ticks: " + t + ")");
        check(g.cells.size() > 1, "areia escorre para blocos vizinhos");

        // Agua em chao aberto se espalha e para.
        g = new VoxelGrid();
        g.solid = (x, y, z) -> y < 0;
        g.pour(0, 0, 0, Mat.WATER, 4096);
        t = settle(g, 3000);
        check(g.total(Mat.WATER) == 4096 && t > 0, "agua em chao aberto assenta (ticks: " + t + ")");

        // Pistao desloca sem apagar; sem espaco, recusa.
        g = new VoxelGrid();
        g.solid = (x, y, z) -> y < 0;
        g.pour(5, 0, 5, Mat.SNOW, 3000);
        check(g.displace(5, 0, 5, Set.of()), "deslocar");
        check(g.cell(5, 0, 5).count == 0 && g.total(Mat.SNOW) == 3000, "deslocamento conserva volume");
        g = new VoxelGrid();
        g.solid = (x, y, z) -> !(x == 0 && y == 0 && z == 0);
        g.pour(0, 0, 0, Mat.WATER, 100);
        check(!g.displace(0, 0, 0, Set.of()) && g.total(Mat.WATER) == 100, "bloco selado recusa");

        // Greedy meshing: cubo cheio = 6 quads; bloco vizinho solido esconde a face.
        GreedyMesher.Sampler full = (x, y, z) -> (x < 0 || y < 0 || z < 0 || x > 15 || y > 15 || z > 15) ? Mat.AIR : Mat.WATER;
        check(GreedyMesher.mesh(full).size() == 6, "cubo cheio vira 6 quads");
        GreedyMesher.Sampler floor = (x, y, z) -> y < 0 ? Mat.WORLD : full.get(x, y, z);
        check(GreedyMesher.mesh(floor).size() == 5, "face encostada no chao e descartada");

        // Parede fina com uma abertura (como uma porta aberta): a agua passa so pelo buraco.
        for (boolean open : new boolean[]{false, true}) {
            VoxelGrid d = new VoxelGrid();
            long[] wall = new long[64];
            for (int y = 0; y < 16; y++)
                for (int z = 0; z < 16; z++)
                    if (!(open && z >= 4 && z < 12 && y < 8)) {
                        int i = VoxelGrid.index(8, y, z);
                        wall[i >> 6] |= 1L << (i & 63);
                    }
            d.solid = new VoxelGrid.Solid() {
                public boolean isSolid(int x, int y, int z) { return y != 0 || z != 0 || x < 0 || x > 1; }
                public long[] partial(int x, int y, int z) { return x == 0 && y == 0 && z == 0 ? wall : null; }
            };
            for (int i = 0; i < 1024; i++) d.set(i % 8, 8 + i / 128, (i / 8) % 16, Mat.WATER);
            settle(d, 2000);
            long beyond = 0;
            for (int x = 9; x < 32; x++)
                for (int y = 0; y < 16; y++)
                    for (int z = 0; z < 16; z++) if (d.get(x, y, z) == Mat.WATER) beyond++;
            check(d.total(Mat.WATER) == 1024 && (open ? beyond > 100 : beyond == 0),
                    (open ? "agua passa pela abertura: " : "parede fina segura a agua: ") + beyond);
        }

        // Queda de 16 m: na vida real com 10 m/s de maximo leva cerca de 2,1 s (42 ticks).
        g = new VoxelGrid();
        g.solid = (x, y, z) -> y < 0;
        g.set(0, 256, 0, Mat.WATER);
        int ticks = 0;
        while (g.get(0, 0, 0) == Mat.AIR && ticks < 500) g.tick(++ticks);
        check(ticks >= 36 && ticks <= 48, "queda de 16 m em " + ticks / 20.0 + " s");

        // Angulo do monte: derrama areia/neve num ponto e mede altura / raio.
        for (byte mat : new byte[]{Mat.SAND, Mat.GRAVEL, Mat.SNOW}) {
            VoxelGrid h = new VoxelGrid();
            h.solid = (x, y, z) -> y < 0;
            for (int i = 0; i < 3; i++) {
                h.pour(0, 2, 0, mat, 4096);
                settle(h, 3000);
            }
            int[] top = new int[4];
            int[] reach = new int[4];
            int[][] dirs = {{1, 0}, {-1, 0}, {0, 1}, {0, -1}};
            double sum = 0;
            for (int d = 0; d < 4; d++) {
                while (h.get(8, top[d], 8) != Mat.AIR) top[d]++;
                while (h.get(8 + dirs[d][0] * reach[d], 0, 8 + dirs[d][1] * reach[d]) != Mat.AIR) reach[d]++;
                sum += Math.toDegrees(Math.atan2(top[d], reach[d]));
            }
            double angle = sum / 4;
            check(angle > 28 && angle < 43, "angulo do monte (material " + mat + "): " + Math.round(angle) + " graus");
        }

        // Geleia mantem a forma; um balde de agua nao vira pelicula invisivel.
        g = new VoxelGrid();
        g.solid = (x, y, z) -> y < 0;
        g.pour(0, 0, 0, Mat.SLIME, 4096);
        settle(g, 2000);
        check(g.cell(0, 0, 0).count == 4096, "slime nao escorre: " + g.cell(0, 0, 0).count);
        g = new VoxelGrid();
        g.solid = (x, y, z) -> y < 0;
        g.pour(0, 3, 0, Mat.SLIME, 4096);
        settle(g, 500);
        check(g.cell(0, 0, 0) != null && g.cell(0, 0, 0).count == 4096 && g.total(Mat.SLIME) == 4096, "geleia cai inteira");
        g = new VoxelGrid();
        g.solid = (x, y, z) -> y < 0;
        g.pour(0, 2, 0, Mat.WATER, 4096);
        settle(g, 3000);
        long bottom = 0, low = 0;
        for (VoxelGrid.Cell c : g.cells.values())
            for (int i = 0; i < 4096; i++) if (c.v[i] != 0) { if (i >> 8 == 0) bottom++; else low++; }
        check(low > bottom, "poca tem espessura: " + bottom + " no fundo, " + low + " acima");

        // Fonte infinita: o bloco fica cheio, sai material, e desligar apaga a fonte.
        g = new VoxelGrid();
        g.solid = (x, y, z) -> y < 0;
        g.toggleSource(0, 2, 0, Mat.WATER);
        for (int i = 1; i <= 100; i++) g.tick(i);
        check(g.cell(0, 2, 0).count == 4096 && g.total(Mat.WATER) > 12000, "fonte continua cheia: " + g.total(Mat.WATER));
        g.toggleSource(0, 2, 0, Mat.WATER);
        check(g.sources.isEmpty() && g.cell(0, 2, 0) == null, "fonte desligada");

        check(Easing.length(0, 16, 0, 48) == 0 && Easing.length(0, 16, 48, 48) == 16, "curva comeca e termina certo");
        check(Easing.visualLength(0, 16, 48, 48) == 16, "mola termina no alvo");
        byte[] data = new byte[4096];
        Arrays.fill(data, 100, 900, Mat.SAND);
        check(Arrays.equals(data, Rle.decode(Rle.encode(data))), "compressao ida e volta");

        System.out.println(failures == 0 ? "TUDO PASSOU" : failures + " falha(s)");
    }
}
