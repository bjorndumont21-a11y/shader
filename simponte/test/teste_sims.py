"""Roda o mod do Sims com o jogo simulado: manda um pacote UDP e confere se o Sim andou."""
import sys, types, socket, time, zipfile


def modulo(nome, **kw):
    m = types.ModuleType(nome)
    m.__dict__.update(kw)
    sys.modules[nome] = m
    return m


class Sim:
    sim_id = 1
    routing_surface = None
    location = None
    position = types.SimpleNamespace(x=100.0, y=5.0, z=200.0)


sim = Sim()
info = types.SimpleNamespace(get_sim_instance=lambda: sim)
alarme = {}
modulo('alarms', add_alarm_real_time=lambda o, t, cb, **kw: alarme.setdefault('cb', cb), cancel_alarm=lambda a: alarme.clear())
modulo('clock', interval_in_real_seconds=lambda s: s)
modulo('services', get_active_sim=lambda: sim, sim_info_manager=lambda: {1: info})
comandos = modulo('sims4.commands', CommandType=types.SimpleNamespace(Live=1), CheatOutput=lambda c: print,
                  Command=lambda *a, **k: (lambda f: f))
mat = modulo('sims4.math', Vector3=lambda x, y, z: (x, y, z), angle_to_yaw_quaternion=lambda a: a,
             Transform=lambda p, o: (p, o), Location=lambda t, s: t)
modulo('sims4', commands=comandos, math=mat)

sys.path.insert(0, sys.argv[1])  # o .ts4script compilado
import simponte_sims

simponte_sims.iniciar()
s = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
for msg in (b'10.00;64.00;20.00;0.0', b'13.00;64.00;18.00;90.0'):
    s.sendto(msg, ('127.0.0.1', 5055))
    time.sleep(0.2)
    alarme['cb'](None)
posicao = sim.location[0]
print('posicao final:', posicao)
assert posicao == (103.0, 5.0, 198.0)
simponte_sims.parar()
print('TESTE DO SIMS PASSOU')
