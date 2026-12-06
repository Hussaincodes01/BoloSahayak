"""CI step: open the envelope the Kotlin PqEnvelopeTest sealed with the test keys (proves both sides agree)."""
import json
import sys

from app.pq import PQKeys, aad_for

vec = json.load(open(sys.argv[1]))
env = json.load(open(sys.argv[2]))
keys = PQKeys(vec["kem_seed"], vec["sig_seed"])
plain = keys.open(env["envelope"], aad_for("case", env["install_id"]))
assert json.loads(plain) == env["expected"], plain
print("Kotlin → Python post-quantum envelope OK:", plain.decode())
