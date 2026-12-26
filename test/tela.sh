#!/bin/bash
# Abre servidor + jogo numa tela virtual, usa os itens com o mouse e tira prints.
mkdir -p run tela
echo eula=true > run/eula.txt
printf 'online-mode=false\nlevel-type=minecraft\\:flat\nspawn-protection=0\ngamemode=creative\nspawn-monsters=false\n' > run/server.properties
printf 'pauseOnLostFocus:false\nonboardAccessibility:false\nskipMultiplayerWarning:true\ntutorialStep:none\nrenderDistance:4\nguiScale:2\njoinedFirstServer:true\n' > run/options.txt
mkfifo /tmp/cmd
(tail -f /tmp/cmd | ./gradlew runServer --no-daemon > tela/servidor.log 2>&1) &
for i in $(seq 1 90); do grep -q 'Done (' tela/servidor.log && break; sleep 4; done
./gradlew runClient -Psodium --no-daemon --args="--quickPlayMultiplayer localhost:25565 --username Teste --width 1280 --height 720" > tela/jogo.log 2>&1 &
for i in $(seq 1 120); do grep -q 'Teste joined' tela/servidor.log && break; sleep 4; done
sleep 30
cmd() { echo "$*" > /tmp/cmd; sleep 1; }
shot() { import -window root "tela/$1.png"; }
W=$(xdotool search --name Minecraft | head -1)
xdotool windowactivate "$W" 2>/dev/null; xdotool windowfocus "$W" 2>/dev/null
xdotool mousemove 640 360
cmd op Teste
cmd gamemode creative Teste
cmd time set noon
cmd gamerule doDaylightCycle false
# $1 nome, $2 item, $3 yaw, $4 pitch
usar() {
  cmd tp Teste 0.5 -60 0.5 $3 $4
  cmd item replace entity Teste weapon.mainhand with $2
  sleep 3
  xdotool mousemove 640 360 click 3
  sleep 1; shot "$1-a"
  sleep 8; shot "$1-b"
}
usar agua-chao minecraft:water_bucket 0 40
cmd pixelfluid clear 32
usar fonte pixelphysics:infinite_water_bucket 0 40
cmd pixelfluid clear 32
cmd tp Teste 0.5 -60 0.5 0 40
cmd item replace entity Teste weapon.mainhand with minecraft:slime_block
sleep 2
cmd tp Teste 0.5 -58 0.5 0 40
cmd setblock 0 -57 3 minecraft:stone
cmd tp Teste 0.5 -58 0.5 0 -5
sleep 2
xdotool mousemove 640 360 click 3
sleep 0.3; shot geleia-caindo
cmd tp Teste 0.5 -60 0.5 0 30
sleep 6; shot geleia-parada
cmd stop
sleep 15
pkill -f runClient; pkill -f KnotClient; true
