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
foto() { cmd tp Teste $2 $3 $4 $5 $6; sleep ${7:-3}; shot "$1"; }
cmd gamemode spectator Teste
# balde no chao plano
cmd setblock 0 -60 6 minecraft:water
foto chao 0.5 -56 0.5 0 40 8
# agua descendo uma escada de pedra
cmd fill 20 -60 4 24 -56 4 minecraft:stone
cmd fill 20 -60 5 24 -57 5 minecraft:stone
cmd fill 20 -60 6 24 -58 6 minecraft:stone
cmd fill 20 -60 7 24 -59 7 minecraft:stone
cmd fill 21 -55 4 23 -53 4 minecraft:water
foto escada-caindo 22.5 -54 13.5 180 25 1
foto escada-depois 22.5 -54 13.5 180 25 20
# piscina cavada e lava
cmd fill 40 -60 4 46 -59 10 minecraft:glass hollow
cmd fill 41 -60 5 45 -59 9 minecraft:air
cmd fill 41 -59 5 43 -55 7 minecraft:water
foto piscina 43.5 -54 -1.5 0 30 25
# poça de perto e porco na água
cmd setblock 80 -60 6 minecraft:water
cmd setblock 81 -60 6 minecraft:water
foto perto 81 -59 2.5 0 35 8
cmd fill 90 -60 4 96 -60 10 minecraft:stone hollow
cmd fill 90 -60 4 96 -60 10 minecraft:stone
cmd fill 91 -60 5 95 -60 9 minecraft:water
cmd summon minecraft:pig 93 -59 7
foto tanque 93.5 -56 1.5 0 40 6
cmd setblock 60 -57 6 minecraft:lava
foto lava 60.5 -56 0.5 0 35 25
sleep 2
cmd stop
sleep 15
pkill -f runClient; pkill -f KnotClient; true
