#!/usr/bin/env python3
"""Compiles every pattern of the app with ICU, the regex engine of Android (the unit tests use Java's).
Run from the root of the repository; needs the ICU library of the system."""
import ctypes, ctypes.util, re, sys, subprocess
lib = ctypes.util.find_library('icui18n') or sys.exit('no ICU library')
version = lib.rsplit('.', 1)[-1]
o = getattr(ctypes.CDLL(lib), 'uregex_open_' + version)
o.restype=ctypes.c_void_p
o.argtypes=[ctypes.c_char_p,ctypes.c_int32,ctypes.c_uint32,ctypes.c_void_p,ctypes.POINTER(ctypes.c_int)]
def err(p):
    b=p.encode('utf-16-le'); e=ctypes.c_int(0); o(b+b'\0\0',len(b)//2,0,None,ctypes.byref(e)); return e.value
assert err('a+')==0 and err('(')!=0
bad=n=0
for f in subprocess.check_output(['git','ls-files','app/src/main'],text=True).split('\n'):
    if not f.endswith('.kt'): continue
    s=open(f).read()
    for m in re.finditer(r'(?:Regex|compile)\(\s*((?:"""(?:.|\n)*?"""|"(?:\\.|[^"\\])*")(?:\s*\+\s*(?:"""(?:.|\n)*?"""|"(?:\\.|[^"\\])*"))*)',s):
        p=''
        for q in re.finditer(r'"""((?:.|\n)*?)"""|"((?:\\.|[^"\\])*)"',m[1]):
            p+= q[1] if q[1] is not None else re.sub(r'\\(.)',lambda x:{'n':'\n','t':'\t'}.get(x[1],x[1]),q[2])
        n+=1; e=err(p)
        if e>0: bad+=1; print('BAD',f.split('/')[-1],e,p)
print(n,'patterns,',bad,'refused')
sys.exit(1 if bad else 0)
