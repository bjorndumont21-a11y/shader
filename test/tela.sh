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
cmd fill 8 -60 8 12 -58 12 minecraft:glass hollow
cmd fill 9 -60 9 11 -58 11 minecraft:air
cmd fill 9 -61 9 11 -61 11 minecraft:stone
cmd tp Teste 10.5 -60 9.3 0 60
cmd item replace entity Teste weapon.mainhand with pixelphysics:infinite_water_bucket
sleep 3
xdotool mousemove 640 360 click 3
sleep 3; shot piscina-inicio
sleep 40
cmd tp Teste 10.5 -60 11.3 180 20
sleep 5
shot piscina-cheia
cmd data get entity Teste Pos
xdotool keydown space; sleep 2; cmd data get entity Teste Pos; shot nadando; sleep 1; cmd data get entity Teste Pos; xdotool keyup space
sleep 4; cmd data get entity Teste Pos
cmd stop
sleep 15
pkill -f runClient; pkill -f KnotClient; true
