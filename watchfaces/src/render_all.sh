#!/bin/bash
# usage: render_all.sh OUTDIR [quality]   renders every layer; rerun to resume
cd "$(dirname "$0")"; export Q=${2:-.4} RESUME=1; O=$1
one(){ mkdir -p "$O/$1"; python3 $1.py "$O/$1" > "$O/$1.log" 2>&1; }
mkdir -p "$O/heroes"
(python3 heroes.py "$O/heroes" plasma,glows,backdrops,particles,frame,hands > "$O/h1.log" 2>&1; python3 heroes.py "$O/heroes" ronin,kitsu,basalt > "$O/h2.log" 2>&1; python3 heroes.py "$O/heroes" solstice > "$O/h3.log" 2>&1) &
(one apex; one chrono) & (one sovereign; one orrery) & wait
grep -A6 'Error' "$O"/*.log && exit 1; echo rendered
