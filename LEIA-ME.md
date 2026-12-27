# PixelPhysics & StretchPistons (Fabric 1.21.1)

## Situação do código
- Testado: física, greedy meshing, curva de animação e compressão (`test/CoreTest.java`, 15 testes).
- NÃO testado: as classes que usam o Minecraft. Elas nunca foram compiladas nem rodadas no jogo,
  porque o ambiente onde foram escritas não acessa os servidores da Mojang e do Fabric.
  Se o build der erro, copie as linhas com `error:` e mande para correção.
- Faça backup ou use um mundo novo de teste.

## Gerar o .jar
### Opção A: no seu computador
1. Instale o JDK 21 (https://adoptium.net, "Temurin 21 LTS"). No Windows, marque "Set JAVA_HOME" e "Add to PATH".
2. Feche e abra o terminal e confira: `java -version` deve mostrar 21.
3. Extraia o zip numa pasta sem acentos, ex.: `C:\mods\pixelphysics`.
4. Abra a pasta no IntelliJ IDEA Community (File > Open, Gradle JVM = 21)
   ou no VS Code com o "Extension Pack for Java".
5. No terminal, dentro da pasta:
   - Windows: `.\gradlew.bat build`
   - Linux/Mac: `chmod +x gradlew && ./gradlew build`
   A primeira vez baixa o Minecraft e demora alguns minutos (precisa de internet).
6. O mod é `build/libs/pixelphysics-1.0.0.jar` (não use o `-sources`).

### Opção B: sem instalar nada (GitHub)
Crie um repositório, envie todo o conteúdo desta pasta (inclusive a pasta oculta `.github`),
abra a aba Actions, espere o build e baixe o artefato `pixelphysics-jar`.

### Instalar
Instale o Fabric Loader para 1.21.1 (fabricmc.net/use) e coloque em `.minecraft/mods`
o seu jar e o Fabric API para 1.21.1. Sodium é opcional.

## Como usar
- Balde de água/lava: despeja micro-pixels. Areia, cascalho e bloco de neve: idem.
- Segurando SHIFT, tudo funciona como no jogo normal.
- `/pixelfluid clear <raio>` e `/pixelfluid toggle` (precisam de cheats/OP).
- Pistões: sinal 1 a 14 estica 1 a 14 blocos; sinal 15 estica 16.

## Arquitetura
**Grade 16x16x16.** Só blocos que têm algo dentro existem na memória, cada um como `byte[4096]`
(4 KB; 1000 blocos cheios = cerca de 4 MB). Um balde são exatamente 4096 micro-pixels.
Nada é `Entity`. Os dados ficam num `SavedData` por dimensão e são salvos com o mundo.

**Simulação (CPU, servidor).** 4 passos por tick. Cada micro-pixel cai; se não pode, desliza na
diagonal (pós) ou anda em direção ao desnível mais próximo (líquidos, até 12 micro-pixels).
Líquido sob outro líquido é empurrado para o lado. Blocos parados "dormem" e não custam simulação.
No máximo 96 blocos ativos por tick.

**Greedy meshing.** Faces encostadas são descartadas e faces vizinhas iguais viram um retângulo só:
um bloco cheio de água passa de 24.576 faces possíveis para 6. A malha é feita por bloco (16x16x16),
assim cada micro-pixel cai exatamente num pixel da textura do atlas e a água continua animada.
Ela fica em cache e só é refeita quando muda; os vértices são enviados a cada quadro pelo
`VertexConsumer` padrão. Desenha até 64 blocos de distância. Sem compute shader nem SSBO.

**Pistões.** O servidor calcula o comprimento com *cubic ease-in-out* e, quando a ponta entra num
novo bloco, empurra blocos (até 12), micro-pixels e entidades e coloca um bloco invisível de colisão.
O cliente refaz a mesma curva com `partialTick` e uma mola leve no final. A haste é uma peça contínua.

## Limitações conhecidas
- Não dá para nadar nos micro-pixels; a lava deles não queima e não há dano.
- Não dá para recolher de volta com balde vazio.
- Lava que toca água vira micro-pedra.
- Vasos comunicantes não são simulados.
- Lajes, escadas e cercas contam como bloco inteiro para o líquido.
- Blocos empurrados pulam de um em um; só a haste e a cabeça são suaves.
- O desempenho no Intel UHD/Iris Xe e a convivência com Sodium ainda não foram medidos.
  Com muitos blocos cheios pode haver queda de FPS e de TPS.

## Estrutura
```
.github/workflows/build.yml
LEIA-ME.md
build.gradle
gradle.properties
gradle/wrapper/gradle-wrapper.jar
gradle/wrapper/gradle-wrapper.properties
gradlew
gradlew.bat
settings.gradle
src/main/java/com/pixelphysics/PixelPhysicsMod.java
src/main/java/com/pixelphysics/client/ClientCells.java
src/main/java/com/pixelphysics/client/MicroRenderer.java
src/main/java/com/pixelphysics/client/PixelPhysicsClient.java
src/main/java/com/pixelphysics/client/StretchPistonRenderer.java
src/main/java/com/pixelphysics/core/Easing.java
src/main/java/com/pixelphysics/core/GreedyMesher.java
src/main/java/com/pixelphysics/core/Mat.java
src/main/java/com/pixelphysics/core/Rle.java
src/main/java/com/pixelphysics/core/VoxelGrid.java
src/main/java/com/pixelphysics/net/Payloads.java
src/main/java/com/pixelphysics/piston/PistonFillerBlock.java
src/main/java/com/pixelphysics/piston/StretchPistonBlock.java
src/main/java/com/pixelphysics/piston/StretchPistonBlockEntity.java
src/main/java/com/pixelphysics/registry/ModBlocks.java
src/main/java/com/pixelphysics/world/FluidCommands.java
src/main/java/com/pixelphysics/world/MicroSync.java
src/main/java/com/pixelphysics/world/MicroWorld.java
src/main/java/com/pixelphysics/world/WorldInteractions.java
src/main/resources/assets/pixelphysics/blockstates/piston_filler.json
src/main/resources/assets/pixelphysics/blockstates/sticky_stretch_piston.json
src/main/resources/assets/pixelphysics/blockstates/stretch_piston.json
src/main/resources/assets/pixelphysics/lang/en_us.json
src/main/resources/assets/pixelphysics/lang/pt_br.json
src/main/resources/assets/pixelphysics/models/block/piston_filler.json
src/main/resources/assets/pixelphysics/models/block/sticky_stretch_piston.json
src/main/resources/assets/pixelphysics/models/block/stretch_piston.json
src/main/resources/assets/pixelphysics/models/item/sticky_stretch_piston.json
src/main/resources/assets/pixelphysics/models/item/stretch_piston.json
src/main/resources/data/minecraft/tags/block/mineable/pickaxe.json
src/main/resources/data/pixelphysics/loot_table/blocks/sticky_stretch_piston.json
src/main/resources/data/pixelphysics/loot_table/blocks/stretch_piston.json
src/main/resources/data/pixelphysics/recipe/sticky_stretch_piston.json
src/main/resources/data/pixelphysics/recipe/stretch_piston.json
src/main/resources/fabric.mod.json
test/CoreTest.java
```
