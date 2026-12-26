# Mod do The Sims 4: move um Sim conforme o Minecraft envia a posicao.
# No jogo: selecione o Sim visitante, abra o console (Ctrl+Shift+C) e digite simponte
import math
import socket

import alarms
import clock
import services
import sims4.commands
import sims4.math

PORTA = 5055


class _Estado:
    sock = None
    alarme = None
    sim_id = None
    origem_mine = None
    origem_sim = None


def _parar():
    if _Estado.alarme is not None:
        alarms.cancel_alarm(_Estado.alarme)
        _Estado.alarme = None
    if _Estado.sock is not None:
        _Estado.sock.close()
        _Estado.sock = None


def _ultimo_pacote():
    ultimo = None
    while True:
        try:
            ultimo = _Estado.sock.recv(1024)
        except OSError:
            return ultimo


def _atualizar(_):
    dados = _ultimo_pacote()
    if dados is None:
        return
    info = services.sim_info_manager().get(_Estado.sim_id)
    sim = info.get_sim_instance() if info is not None else None
    if sim is None:
        return
    try:
        x, _y, z, giro = (float(v) for v in dados.decode("utf-8").split(";"))
    except ValueError:
        return
    if _Estado.origem_mine is None:
        _Estado.origem_mine = (x, z)
        _Estado.origem_sim = sim.position
    base = _Estado.origem_sim
    posicao = sims4.math.Vector3(
        base.x + x - _Estado.origem_mine[0],
        base.y,
        base.z + z - _Estado.origem_mine[1])
    orientacao = sims4.math.angle_to_yaw_quaternion(-math.radians(giro))
    transform = sims4.math.Transform(posicao, orientacao)
    sim.location = sims4.math.Location(transform, sim.routing_surface)


@sims4.commands.Command("simponte", command_type=sims4.commands.CommandType.Live)
def iniciar(_connection=None):
    saida = sims4.commands.CheatOutput(_connection)
    sim = services.get_active_sim()
    if sim is None:
        saida("Selecione um Sim primeiro.")
        return
    _parar()
    _Estado.sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    _Estado.sock.bind(("0.0.0.0", PORTA))
    _Estado.sock.setblocking(False)
    _Estado.sim_id = sim.sim_id
    _Estado.origem_mine = None
    _Estado.alarme = alarms.add_alarm_real_time(
        _Estado, clock.interval_in_real_seconds(0.5), _atualizar,
        repeating=True, use_sleep_time=False)
    saida("Simponte ligado. Ande no Minecraft.")


@sims4.commands.Command("simponte.parar", command_type=sims4.commands.CommandType.Live)
def parar(_connection=None):
    _parar()
    sims4.commands.CheatOutput(_connection)("Simponte desligado.")
