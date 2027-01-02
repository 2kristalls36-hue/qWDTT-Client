"""Build a Go -overlay that always takes runtime.cputicks' fallback on Android x86_64."""

import json
import sys
from pathlib import Path

goroot, out = map(Path, sys.argv[1:])
source = goroot / "src/runtime/asm_amd64.s"
asm = source.read_text(encoding="utf-8")
start = asm.index("TEXT runtime·cputicks(SB)")
end = asm.index("\nTEXT ", start)
clock = asm[start:end]
if clock.count("\tRDTSCP\n") != 1 or "\nfences:\n" not in clock or "\tRDTSC\n" not in clock:
    sys.exit("Unexpected Go runtime.cputicks implementation. Check the x86_64 fallback.")

replacement = out / source.name
clock = clock.replace("\tRDTSCP\n", "\tJMP\tfences\n")
replacement.write_text(asm[:start] + clock + asm[end:], encoding="utf-8")
(out / "overlay.json").write_text(json.dumps({"Replace": {str(source): str(replacement)}}))
