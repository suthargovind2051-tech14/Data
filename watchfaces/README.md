# Atelier watch faces for Galaxy Watch5

Eight original Watch Face Format faces, 450 x 450, Wear OS 4 (One UI 5 Watch) or later.

| Face | What moves | What you can change |
|---|---|---|
| Apex RS | tourbillon, balance, four gears, battery and step pointers | accent, carbon bezel, bridges, hands, seconds, 2 data windows |
| Sovereign | sunray that follows wrist tilt, real moonphase | dial, 9 bezels, markers, hands, seconds, 1 data window |
| Chrono GT | beating open-heart balance, two live subdials | dial, ceramic bezel, subdials, metal, seconds colour, what each subdial shows |
| Orrery | orbiting carousel, turning Earth, cut stone, tourbillon | metal, bezel stones, sky, time dial, orbit speed |
| Ronin-X | plasma visor with sweeping scanner | armour, energy, backdrop, ring, time style, 2 data slots |
| Kitsu | nine swaying tails, blink and wink | mask, energy, backdrop, ring, time style, 2 data slots |
| Basalt | lava flowing in the cracks, heartbeat glow, floating shards | stone, energy, backdrop, ring, time style, 2 data slots |
| Solstice | galaxy in the hood, rippling cloak, star streaks | cloak, energy, backdrop, ring, time style, 2 data slots |

## Install

1. Watch: Settings > About watch > Software information, tap **Software version** seven times.
2. Developer options: turn on **ADB debugging** and **Wireless debugging**, then **Pair new device**.
3. Computer on the same Wi-Fi, with Android platform-tools:

       adb pair IP:PAIR_PORT CODE
       adb connect IP:PORT
       adb install dist/apex.apk

4. Touch and hold the watch face, pick the new one, tap **Customise**.

## Rebuild

    pip install bpy pillow scipy shapely xmlschema        # Python 3.13
    src/render_all.sh /tmp/layers .3                      # Blender Cycles, resumable
    ANDROID_HOME=... python3 src/build.py /tmp/layers /tmp/build --apk --web
    python3 src/validate.py WFF_SCHEMA_DIR /tmp/build

`src/kit.py` is the CAD and render kit, `src/<face>.py` the 3D models, `src/faces.py` the scene graphs and settings.
APKs are signed with `atelier.jks`, created on first build and never committed; keep it if you want later builds to install as updates.

Fonts are SIL OFL (Saira, Marcellus, Cinzel, Chakra Petch). Land outlines are Natural Earth, public domain.
The designs are originals and are not affiliated with any watch brand or studio.
