# Reticulum interop test

OffArk talks Reticulum (RNS) + LXMF on the local Wi-Fi so it can exchange messages with Sideband,
MeshChat, NomadNet and other LXMF apps without extra hardware (`app/.../org/offark/app/rns`,
docs/DISENO_MESH.md §6). `RnsInteropTest` checks it against the official Python implementation.

```bash
python -m venv rnsenv
rnsenv/Scripts/python -m pip install rns lxmf        # tested with rns 1.6.1, lxmf 1.3.1
export OFFARK_RNS_PYTHON=$PWD/rnsenv/Scripts/python.exe
cd app && ./gradlew :composeApp:testDebugUnitTest --tests "org.offark.app.rns.*"
```

`interop_peer.py` runs RNS on a UDP interface on localhost (ports 47242/47243), announces as
"PyPeer", sends an OPPORTUNISTIC and a DIRECT (link) message to the first "OffArk test" it hears and
prints what it receives. Without `OFFARK_RNS_PYTHON` the test is skipped; `RnsTest` covers the same
format offline with vectors taken from Python.
