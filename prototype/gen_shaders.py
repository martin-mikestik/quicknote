#!/usr/bin/env python3
"""Copies the shaders from prototype/smoke.html into SmokeShaders.java. Run from the repository root."""
import re

SRC = 'prototype/smoke.html'
OUT = 'app/src/com/quicknote/app/SmokeShaders.java'

src = open(SRC).read()


def template(name):
    return re.search(r'const ' + name + r' = `(.*?)`;', src, re.S).group(1)


def literal(text):
    lines = text.split('\n')
    return '\n            + '.join(
        '"' + l.replace('\\', '\\\\').replace('"', '\\"') + ('\\n' if i < len(lines) - 1 else '') + '"'
        for i, l in enumerate(lines))


head = template('HEAD')
start = src.index('const FRAG = {')
block = src[start:src.index('\n};', start)]
frags = {m.group(1): head + m.group(2) for m in re.finditer(r'\n  (\w+): HEAD \+ `(.*?)`,', block, re.S)}
assert len(frags) == 9, sorted(frags)
out = ['package com.quicknote.app;', '', '/**',
       ' * GLSL ES 3.00 shaders for SmokeView, generated from prototype/smoke.html by',
       ' * prototype/gen_shaders.py. Tune the look there, then run the script; do not edit by hand.',
       ' */', 'final class SmokeShaders {', '    private SmokeShaders() { }', '',
       '    static final String VERTEX = ' + literal(template('VERT')) + ';', '',
       '    static final String[][] FRAGMENTS = {']
out += ['        {"%s", %s},' % (k, literal(v)) for k, v in frags.items()]
out += ['    };', '}', '']
open(OUT, 'w').write('\n'.join(out))
print('wrote', OUT, 'with', len(frags), 'fragment shaders')
