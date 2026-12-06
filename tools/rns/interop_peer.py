"""Reference LXMF peer for RnsInteropTest (tools/rns/README.md).

Runs the official Reticulum + LXMF (pip install rns lxmf) on a UDP interface that talks to the Kotlin
test on localhost, announces as "PyPeer", sends one opportunistic message to the first OffArk
announce it hears, and prints every message it receives as RECEIVED:<content>.

usage: python interop_peer.py <config dir> <listen port> <forward port>
"""
import os
import sys
import time

import RNS
import LXMF

cfg_dir, listen_port, forward_port = sys.argv[1], int(sys.argv[2]), int(sys.argv[3])
os.makedirs(cfg_dir, exist_ok=True)
with open(os.path.join(cfg_dir, "config"), "w") as f:
    f.write(f"""[reticulum]
  enable_transport = False
  share_instance = No
[logging]
  loglevel = 2
[interfaces]
  [[OffArk test]]
    type = UDPInterface
    interface_enabled = True
    listen_ip = 127.0.0.1
    listen_port = {listen_port}
    forward_ip = 127.0.0.1
    forward_port = {forward_port}
""")

reticulum = RNS.Reticulum(configdir=cfg_dir)
router = LXMF.LXMRouter(storagepath=os.path.join(cfg_dir, "lxmf"))
identity = RNS.Identity()
me = router.register_delivery_identity(identity, display_name="PyPeer")


def delivered(message):
    print("RECEIVED:" + message.content_as_string(), flush=True)


router.register_delivery_callback(delivered)

sent_to = set()


class AnnounceHandler:
    aspect_filter = "lxmf.delivery"

    def received_announce(self, destination_hash, announced_identity, app_data):
        name = LXMF.display_name_from_app_data(app_data)
        print("ANNOUNCE:" + RNS.hexrep(destination_hash, delimit=False) + ":" + str(name), flush=True)
        if name == "OffArk test" and destination_hash not in sent_to:
            sent_to.add(destination_hash)
            dest = RNS.Destination(announced_identity, RNS.Destination.OUT, RNS.Destination.SINGLE, "lxmf", "delivery")
            m = LXMF.LXMessage(dest, me, "hola desde python", "", desired_method=LXMF.LXMessage.OPPORTUNISTIC)
            m.register_delivery_callback(lambda msg: print("PROVED", flush=True))
            router.handle_outbound(m)
            # Sideband's default: DIRECT, over a Reticulum link.
            d = LXMF.LXMessage(dest, me, "directo desde python", "", desired_method=LXMF.LXMessage.DIRECT)
            d.register_delivery_callback(lambda msg: print("PROVED_DIRECT", flush=True))
            router.handle_outbound(d)


RNS.Transport.register_announce_handler(AnnounceHandler())
print("READY:" + RNS.hexrep(me.hash, delimit=False), flush=True)
end = time.time() + float(os.environ.get("PEER_SECONDS", "40"))
while time.time() < end:
    router.announce(me.hash)
    time.sleep(3)
