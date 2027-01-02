"""Rebuild original pixel-art assets and synthesized sounds (Pillow + ffmpeg).

Generated assets are committed; players and Java builds need neither dependency.
"""
from pathlib import Path
import json
import math
import random
import struct
import subprocess
import tempfile
import wave
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1] / 'src/main/resources'
ASSETS = ROOT / 'assets/accesscontrol'
DATA = ROOT / 'data/accesscontrol'
COLORS = ['#46d88b', '#4eb9ff', '#ddabff', '#ffc958']


def write_json(path, value):
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(value, ensure_ascii=False, indent=2) + '\n', encoding='utf-8')


def texture(path, image):
    target = ASSETS / 'textures' / (path + '.png')
    target.parent.mkdir(parents=True, exist_ok=True)
    image.save(target)


def model(name, value):
    write_json(ASSETS / 'models' / (name + '.json'), value)


def item(name, block=False):
    write_json(ASSETS / 'items' / (name + '.json'), {
        'model': {'type': 'minecraft:model', 'model': f'accesscontrol:{"block" if block else "item"}/{name}'}})


def box(start, end, tex, front=None):
    return {'from': start, 'to': end, 'faces': {
        side: {'texture': front if front and side == 'north' else tex}
        for side in ['north', 'south', 'east', 'west', 'up', 'down']}}


def make_cards():
    # Different color, printed number, stripe count, and circuit layout per clearance.
    for level, color in enumerate(COLORS, 1):
        name = f'access_card_{level}'
        im = Image.new('RGBA', (32, 32))
        d = ImageDraw.Draw(im)
        d.rounded_rectangle((2, 5, 29, 26), radius=2, fill='#142634', outline='#c8dce4', width=1)
        d.rectangle((3, 6, 28, 10), fill=color)
        d.rectangle((5, 13, 11, 19), fill='#d8b96c', outline='#8c733d')
        d.line((8, 13, 8, 19), fill='#806637')
        d.line((5, 16, 11, 16), fill='#806637')
        d.text((18, 10), str(level), fill=color, stroke_width=0)
        for i in range(level):
            d.rectangle((5 + i * 5, 22, 7 + i * 5, 23), fill=color)
        for i in range(level + 1):
            d.line((13, 13 + i * 2, 15 + i, 13 + i * 2), fill='#526d7a')
        texture('item/' + name, im)
        model('item/' + name, {'parent': 'minecraft:item/generated', 'textures': {'layer0': f'accesscontrol:item/{name}'}})
        item(name)

    # Master card: black body, gold frame and star, a stripe in every clearance color.
    im = Image.new('RGBA', (32, 32)); d = ImageDraw.Draw(im)
    d.rounded_rectangle((2, 5, 29, 26), radius=2, fill='#15131c', outline='#f2c95c', width=1)
    for i, color in enumerate(COLORS): d.rectangle((4 + i * 6, 7, 9 + i * 6, 9), fill=color)
    d.rectangle((5, 13, 11, 19), fill='#d8b96c', outline='#8c733d')
    d.line((8, 13, 8, 19), fill='#806637'); d.line((5, 16, 11, 16), fill='#806637')
    d.polygon([(21, 11), (23, 15), (27, 16), (24, 18), (25, 22), (21, 20), (17, 22), (18, 18), (15, 16), (19, 15)], fill='#ffd96b')
    d.line((5, 23, 13, 23), fill='#f2c95c')
    texture('item/access_card_master', im)
    model('item/access_card_master', {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'accesscontrol:item/access_card_master'}})
    item('access_card_master')


def make_readers():
    body = Image.new('RGBA', (32, 32), '#283746')
    d = ImageDraw.Draw(body)
    for x in range(0, 32, 8):
        d.line((x, 0, x, 31), fill='#314452')
    texture('block/reader_body', body)
    variants = {}
    for level in range(1, 5):
        for status, color in enumerate(['#50bad2', '#45f294', '#ff555e']):
            name = f'reader_l{level}_s{status}'
            im = Image.new('RGBA', (32, 32), '#17222f')
            d = ImageDraw.Draw(im)
            d.rectangle((0, 0, 31, 31), outline='#70899c', width=2)
            d.rectangle((4, 4, 27, 17), fill='#0c141c', outline='#3a5567')
            d.text((8, 4), 'L' + str(level), fill=COLORS[level - 1])
            d.rectangle((5, 22, 26, 24), fill='#080e16')
            d.line((6, 25, 25, 25), fill='#597082')
            d.rectangle((4, 28, 27, 29), fill=color)
            for x, y in [(2, 2), (29, 2), (2, 29), (29, 29)]:
                d.point((x, y), fill='#b0c5cf')
            texture('block/' + name, im)
            elem = box([4, 3, 13], [12, 13, 16], '#body', '#front')
            # Full texture on the front despite the narrower wall-mounted geometry.
            elem['faces']['north']['uv'] = [0, 0, 16, 16]
            elem['faces']['north']['light_emission'] = 8 if status else 0
            model('block/' + name, {'parent': 'minecraft:block/block', 'ambientocclusion': False,
                'textures': {'body': 'accesscontrol:block/reader_body', 'front': f'accesscontrol:block/{name}',
                             'particle': 'accesscontrol:block/reader_body'}, 'elements': [elem]})
            for facing, rotation in [('north', 0), ('east', 90), ('south', 180), ('west', 270)]:
                variants[f'facing={facing},required_level={level},status={status}'] = {
                    'model': 'accesscontrol:block/' + name, 'y': rotation}
    write_json(ASSETS / 'blockstates/card_reader.json', {'variants': variants})
    model('block/card_reader', {'parent': 'accesscontrol:block/reader_l1_s0',
        'display': {'gui': {'rotation': [25, 225, 0], 'translation': [0, 0, 0], 'scale': [1.4, 1.4, 1.4]}}})
    item('card_reader', True)


def door_texture(name, tech, window):
    rng = random.Random(42)
    im = Image.new('RGBA', (32, 64), '#c0c7c9' if not tech else '#172632')
    d = ImageDraw.Draw(im)
    for y in range(64):
        for x in range(32):
            base = (184, 194, 198) if not tech else (27, 43, 56)
            n = rng.randrange(-5, 6)
            d.point((x, y), fill=tuple(v + n for v in base) + (255,))
    d.rectangle((0, 0, 31, 63), outline='#354653', width=2)
    d.rectangle((3, 3, 28, 60), outline='#627783' if not tech else '#3e657c')
    d.line((4, 32, 27, 32), fill='#627783' if not tech else '#0b151e', width=2)
    for x in (4, 27):
        for y in (4, 29, 35, 59):
            d.rectangle((x, y, x + 1, y + 1), fill='#e2edf0')
    if tech:
        d.rectangle((5, 7, 6, 56), fill='#47e1e8')
        d.rectangle((25, 7, 26, 56), fill='#47e1e8')
        d.line((10, 5, 21, 5), fill='#67edf0')
        d.rectangle((12, 41, 20, 52), fill='#101b24', outline='#54768b')
        for y in (44, 47, 50):
            d.line((14, y, 18, y), fill='#608c9c')
    else:
        for y in (40, 44, 48, 52):
            d.line((9, y, 22, y), fill='#5c6f7a')
        d.rectangle((23, 30, 25, 36), fill='#425867')
    if window:
        d.rectangle((8, 8, 23, 23), fill='#101e28', outline='#91b8c8', width=2)
        # Cutout glass: clear interior, diagonal specular pixels and a cross brace.
        d.rectangle((10, 10, 21, 21), fill=(0, 0, 0, 0))
        d.line((11, 12, 16, 10), fill='#a1d9e8')
        d.line((17, 21, 21, 19), fill='#a1d9e8')
        d.line((10, 16, 21, 16), fill='#506d7d')
    texture('block/' + name + '_top', im.crop((0, 0, 32, 32)))
    texture('block/' + name + '_bottom', im.crop((0, 32, 32, 64)))
    icon = Image.new('RGBA', (32, 32))
    icon.alpha_composite(im.resize((14, 28), Image.Resampling.NEAREST), (9, 2))
    texture('item/' + name, icon)


def hinged_door(name):
    # Vanilla rotations, hinges and open models are mirrored here without importing assets.
    rotations = {'east': 0, 'south': 90, 'west': 180, 'north': 270}
    variants = {}
    for half, part in [('lower', 'bottom'), ('upper', 'top')]:
        for hinge in ['left', 'right']:
            for opened in [False, True]:
                suffix = f'{part}_{hinge}' + ('_open' if opened else '')
                model('block/' + name + '_' + suffix, {'parent': 'minecraft:block/door_' + suffix,
                    'textures': {'top': f'accesscontrol:block/{name}_top', 'bottom': f'accesscontrol:block/{name}_bottom'}})
                for facing, rot in rotations.items():
                    y = (rot + (90 if hinge == 'left' else 270)) % 360 if opened else rot
                    variants[f'facing={facing},half={half},hinge={hinge},open={str(opened).lower()}'] = {
                        'model': f'accesscontrol:block/{name}_{suffix}', 'y': y}
    write_json(ASSETS / 'blockstates' / (name + '.json'), {'variants': variants})
    model('item/' + name, {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'accesscontrol:item/' + name}})
    item(name)


def make_doors():
    for name, tech, window in [('sealed_iron_door', False, False), ('windowed_iron_door', False, True),
            ('sliding_tech_door', True, False), ('windowed_sliding_tech_door', True, True)]:
        door_texture(name, tech, window)
        hinged_door(name)
        if tech:
            panel = 'tech_window_panel' if window else 'tech_panel'
            pv = {}
            for half, part in [('lower', 'bottom'), ('upper', 'top')]:
                # Default north-facing slab matches DoorBlock's closed collision shape.
                elem = box([0, 0, 13], [16, 16, 16], '#panel')
                for side in ['north', 'south']:
                    elem['faces'][side]['uv'] = [0, 0, 16, 16]
                model(f'block/{panel}_{part}', {'parent': 'minecraft:block/block', 'ambientocclusion': False,
                    'textures': {'panel': f'accesscontrol:block/{name}_{part}', 'particle': f'accesscontrol:block/{name}_{part}'},
                    'elements': [elem]})
                for facing, rot in [('north', 0), ('east', 90), ('south', 180), ('west', 270)]:
                    pv[f'facing={facing},half={half}'] = {'model': f'accesscontrol:block/{panel}_{part}', 'y': rot}
            write_json(ASSETS / 'blockstates' / (panel + '.json'), {'variants': pv})


def make_data():
    for name in ['card_reader', 'sealed_iron_door', 'windowed_iron_door', 'sliding_tech_door', 'windowed_sliding_tech_door']:
        condition = {'condition': 'minecraft:survives_explosion'}
        if name != 'card_reader':
            condition = {'condition': 'minecraft:block_state_property', 'block': 'accesscontrol:' + name, 'properties': {'half': 'lower'}}
        write_json(DATA / 'loot_table/blocks' / (name + '.json'), {'type': 'minecraft:block', 'pools': [
            {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'accesscontrol:' + name}],
             'conditions': [condition] + ([] if name == 'card_reader' else [{'condition': 'minecraft:survives_explosion'}])}]})
    def recipe(name, pattern, key, count=1):
        write_json(DATA / 'recipe' / (name + '.json'), {'type': 'minecraft:crafting_shaped', 'category': 'redstone',
            'pattern': pattern, 'key': {k: v for k, v in key.items()}, 'result': {'id': 'accesscontrol:' + name, 'count': count}})
    recipe('card_reader', ['IRI', 'CQC', 'IRI'], {'I': 'minecraft:iron_ingot', 'R': 'minecraft:redstone', 'C': 'minecraft:copper_ingot', 'Q': 'minecraft:quartz'})
    recipe('sealed_iron_door', ['II', 'II', 'II'], {'I': 'minecraft:iron_block'})
    recipe('windowed_iron_door', ['G', 'D'], {'G': 'minecraft:glass_pane', 'D': 'accesscontrol:sealed_iron_door'})
    recipe('sliding_tech_door', ['QCQ', 'PDP', 'QRQ'], {'Q': 'minecraft:quartz', 'C': 'minecraft:copper_ingot', 'P': 'minecraft:piston', 'D': 'accesscontrol:sealed_iron_door', 'R': 'minecraft:redstone'})
    recipe('windowed_sliding_tech_door', ['G', 'D'], {'G': 'minecraft:glass_pane', 'D': 'accesscontrol:sliding_tech_door'})
    # Cards intentionally have no survival recipes: otherwise anyone could craft clearance.
    write_json(ROOT / 'data/minecraft/tags/block/mineable/pickaxe.json', {'replace': False, 'values': [
        'accesscontrol:' + n for n in ['card_reader', 'sealed_iron_door', 'windowed_iron_door', 'sliding_tech_door', 'windowed_sliding_tech_door']]})


def make_language():
    zh = {
        'itemGroup.accesscontrol': '门禁系统',
        'block.accesscontrol.card_reader': '门禁读卡器',
        'block.accesscontrol.sealed_iron_door': '全封闭铁制安防门',
        'block.accesscontrol.windowed_iron_door': '观察窗铁制安防门',
        'block.accesscontrol.sliding_tech_door': '全封闭科技移门',
        'block.accesscontrol.windowed_sliding_tech_door': '观察窗科技移门',
        'message.accesscontrol.granted': '验证通过 · 所需权限 L%s',
        'message.accesscontrol.denied': '权限不足 · 需要 L%s 或更高级门禁卡',
        'message.accesscontrol.op_only': '权限不足 · 无法修改门禁设置',
        'message.accesscontrol.config_saved': '门禁已设置为 L%s 及以上可通行',
        'message.accesscontrol.config_rejected': '配置失败：请靠近门禁并确认 OP 权限',
        'screen.accesscontrol.title': '门禁权限配置',
        'screen.accesscontrol.minimum': '选择最低通行权限',
        'screen.accesscontrol.rule': 'L%s 及更高级别的卡可以通行',
        'screen.accesscontrol.save': '保存设置',
        'subtitles.accesscontrol.reader_granted': '门禁：验证通过',
        'subtitles.accesscontrol.reader_denied': '门禁：拒绝通行',
        'subtitles.accesscontrol.pneumatic_open': '气动门开启',
        'subtitles.accesscontrol.pneumatic_close': '气动门关闭',
    }
    en = dict(zip(zh.keys(), [
        'Access Control', 'Card Reader', 'Sealed Iron Security Door', 'Windowed Iron Security Door',
        'Sealed Sliding Tech Door', 'Windowed Sliding Tech Door',
        'Access granted · Required clearance L%s', 'Access denied · Clearance L%s or higher required',
        'Access denied · You cannot change these settings',
        'Reader now requires clearance L%s or higher', 'Configuration rejected: check operator permission and distance',
        'Reader Configuration', 'Choose minimum clearance', 'L%s and higher cards are accepted', 'Save',
        'Reader grants access', 'Reader denies access', 'Pneumatic door opens', 'Pneumatic door closes']))
    for level in range(1, 5):
        zh[f'item.accesscontrol.access_card_{level}'] = f'L{level} 门禁卡'
        en[f'item.accesscontrol.access_card_{level}'] = f'Level {level} Access Card'
    write_json(ASSETS / 'lang/zh_cn.json', zh)
    write_json(ASSETS / 'lang/en_us.json', en)


def make_sounds():
    rate = 22050
    for name, duration in [('reader_granted', .24), ('reader_denied', .36), ('pneumatic_open', .52), ('pneumatic_close', .56)]:
        rng = random.Random(name)
        samples = []
        low = 0
        for i in range(int(rate * duration)):
            t = i / rate
            if name.startswith('reader'):
                granted = name.endswith('granted')
                freq = (880 if t < .11 else 1320) if granted else 185
                env = min(1, t / .012) * min(1, (duration - t) / .04)
                value = math.sin(2 * math.pi * freq * t) * .28 * env
                if not granted: value += math.sin(2 * math.pi * 233 * t) * .13 * env
            else:
                noise = rng.uniform(-1, 1)
                low = .82 * low + .18 * noise
                hiss = noise - low
                env = min(1, t / .04) * max(0, 1 - t / duration) ** .7
                value = hiss * .20 * env + low * .35 * env
                value += math.sin(2 * math.pi * (90 * t - 25 * t * t)) * .10 * env
                impact = max(0, 1 - abs(t - duration * .83) / .025)
                value += low * .6 * impact
            samples.append(struct.pack('<h', int(max(-1, min(1, value)) * 32767)))
        target = ASSETS / 'sounds' / (name + '.ogg')
        target.parent.mkdir(parents=True, exist_ok=True)
        with tempfile.TemporaryDirectory() as temp:
            wav = Path(temp) / 'source.wav'
            with wave.open(str(wav), 'wb') as f:
                f.setnchannels(1); f.setsampwidth(2); f.setframerate(rate); f.writeframes(b''.join(samples))
            subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', str(wav), '-c:a', 'libvorbis', '-q:a', '5', str(target)], check=True)
    # The voice_* clips come from generate_voice.py, which needs a speech model.
    write_json(ASSETS / 'sounds.json', {name: {'subtitle': 'subtitles.accesscontrol.' + name,
        'sounds': ['accesscontrol:' + name]} for name in ['reader_granted', 'reader_denied', 'voice_welcome', 'voice_goodbye', 'voice_allowed', 'voice_denied', 'pneumatic_open', 'pneumatic_close']})


def make_expansion():
    def panel_models(panel, textures, elements_by_half):
        variants = {}
        for half, part in [('lower', 'bottom'), ('upper', 'top')]:
            model(f'block/{panel}_{part}', {'parent': 'minecraft:block/block', 'ambientocclusion': False,
                'textures': textures | {'particle': textures.get('panel', textures.get('body'))},
                'elements': elements_by_half[half]})
            for facing, rot in [('north', 0), ('east', 90), ('south', 180), ('west', 270)]:
                variants[f'facing={facing},half={half}'] = {'model': f'accesscontrol:block/{panel}_{part}', 'y': rot}
        write_json(ASSETS / 'blockstates' / (panel + '.json'), {'variants': variants})
        return variants

    for name, panel, glass in [('glass_sliding_tech_door', 'glass_tech_panel', True),
                               ('industrial_sliding_door', 'industrial_panel', False)]:
        im = Image.new('RGBA', (32, 64), (83, 197, 219, 42) if glass else '#d7dedf')
        d = ImageDraw.Draw(im)
        if glass:
            # One continuous sheet over both halves: nothing opaque crosses the
            # block seam, and the sides stay clear so paired leaves read as one pane.
            for y in (5, 59): d.line((4, y, 27, y), fill='#c3ffff', width=1)
            for y in (12, 40):
                # Strokes plus their mirror image form a diamond lattice on each side.
                for x0, y0, x1, y1, alpha in [(17, y + 5, 26, y + 1, 75), (5, y + 4, 14, y, 100)]:
                    d.line((x0, y0, x1, y1), fill=(201, 255, 255, alpha), width=1)
                    d.line((31 - x0, y0, 31 - x1, y1), fill=(201, 255, 255, alpha), width=1)
            for x in (0, 31): d.line((x, 0, x, 63), fill=(150, 226, 238, 120))
            for y0, y1, light in [(0, 2, 3), (61, 63, 60)]:
                d.rectangle((0, y0, 31, y1), fill='#5b7f8e')
                d.line((0, light, 31, light), fill='#6bf4ef')
            d.rectangle((24, 29, 27, 35), fill='#174c60', outline='#80fff3')
        else:
            d.rectangle((0, 0, 31, 63), outline='#344653', width=2)
            for x in (3, 26): d.rectangle((x, 3, x + 2, 60), fill='#f3a542')
            d.rectangle((8, 6, 23, 26), fill='#223443', outline='#7894a1')
            for y in (10, 14, 18, 22): d.line((10, y, 21, y), fill='#5e7d8a')
            d.polygon([(8, 33), (16, 38), (24, 33), (24, 38), (16, 43), (8, 38)], fill='#ed9735')
            d.polygon([(8, 43), (16, 48), (24, 43), (24, 48), (16, 53), (8, 48)], fill='#344653')
            d.line((7, 30, 24, 30), fill='#324452', width=2)
            for x in (4, 27):
                for y in (3, 29, 60): d.point((x, y), fill='#ffffff')
        geometry = {}
        for half, part, region in [('lower', 'bottom', (0, 32, 32, 64)), ('upper', 'top', (0, 0, 32, 32))]:
            texture(f'block/{name}_{part}', im.crop(region))
            elem = box([0, 0, 14 if glass else 13], [16, 16, 15.5 if glass else 16], '#' + part)
            for side in ['north', 'south']: elem['faces'][side]['uv'] = [0, 0, 16, 16]
            if glass:
                # Internal faces between the halves would show through as a seam.
                del elem['faces']['up' if half == 'lower' else 'down']
                for side in ['east', 'west']: elem['faces'][side]['uv'] = [0, 0, .5, 16]
                edge = [0, 15.5, 16, 16] if half == 'lower' else [0, 0, 16, .5]
                elem['faces']['down' if half == 'lower' else 'up']['uv'] = edge
                # Mirror one side so the handle sits at the same spot front and back.
                elem['faces']['north']['uv'] = [16, 0, 0, 16]
            geometry[half] = [elem]
        variants = panel_models(panel, {'bottom': f'accesscontrol:block/{name}_bottom',
            'top': f'accesscontrol:block/{name}_top', 'panel': f'accesscontrol:block/{name}_bottom'}, geometry)
        if glass:
            # Right-hinged leaf: handle on the opposite, leading edge.
            for elems in geometry.values():
                elems[0]['faces']['north']['uv'] = [0, 0, 16, 16]
                elems[0]['faces']['south']['uv'] = [16, 0, 0, 16]
            panel_models(panel + '_right', {'bottom': f'accesscontrol:block/{name}_bottom',
                'top': f'accesscontrol:block/{name}_top', 'panel': f'accesscontrol:block/{name}_bottom'}, geometry)
        write_json(ASSETS / 'blockstates' / (name + '.json'), {'variants': variants})
        icon = Image.new('RGBA', (32, 32)); icon.alpha_composite(im.resize((14, 28), Image.Resampling.NEAREST), (9, 2))
        texture('item/' + name, icon)
        model('item/' + name, {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'accesscontrol:item/' + name}})
        item(name)

    body = Image.new('RGBA', (32, 32), '#9eafb6'); d = ImageDraw.Draw(body)
    for y in range(1, 32, 4): d.line((0, y, 31, y), fill='#abbac0')
    texture('block/gate_body', body)
    fence = Image.new('RGBA', (32, 32), '#7f929b'); d = ImageDraw.Draw(fence)
    # Two-pixel bars and rails: lit edge, darker edge, in the cabinet's palette.
    for x in range(0, 32, 2): d.line((x, 0, x, 31), fill='#b4c2c7')
    texture('block/gate_fence', fence)
    for part in ['bottom', 'top']:
        im = Image.new('RGBA', (32, 32), '#0d1720'); d = ImageDraw.Draw(im)
        d.rectangle((0, 0, 31, 31), outline='#344654', width=2)
        if part == 'bottom':
            d.ellipse((9, 7, 23, 22), fill='#162d4e')
            d.polygon([(16, 9), (22, 15), (18, 15), (18, 21), (14, 21), (14, 15), (10, 15)], fill='#9de9ff')
            d.line((3, 29, 28, 29), fill='#406276')
        else:
            d.rectangle((4, 1, 27, 9), fill='#c4cfd0', outline='#536977')
            d.rectangle((7, 3, 24, 7), fill='#091820')
            d.line((9, 5, 22, 5), fill='#60dfd5')
        texture('block/gate_front_' + part, im)
    scanner = Image.new('RGBA', (32, 32), '#0e1c27'); d = ImageDraw.Draw(scanner)
    d.rectangle((6, 6, 25, 25), outline='#5f929a', width=2)
    for r in (5, 10, 15): d.arc((10 - r//3, 10 - r//3, 18 + r//2, 18 + r//2), 210, 340, fill='#72f7e0', width=1)
    texture('block/gate_scanner', scanner)
    for side in ['left', 'right']:
        x0, x1 = (8, 16) if side == 'left' else (0, 8)
        geom = {}
        for half, part in [('lower', 'bottom'), ('upper', 'top')]:
            height = 16 if half == 'lower' else 6
            elems = [box([x0, 0, 1], [x1, height, 15], '#body')]
            for front, z0, z1 in [('north', .94, 1), ('south', 15, 15.06)]:
                e = box([x0 + .6, .1, z0], [x1 - .6, height, z1], '#front_' + part)
                e['faces'][front]['uv'] = [0, 0, 16, 16 if half == 'lower' else 6]
                elems.append(e)
            if half == 'upper':
                e = box([x0 + 1, 6.01, 3], [x1 - 1, 6.03, 13], '#scanner')
                e['faces']['up']['uv'] = [0, 0, 16, 16]
                elems.append(e)
            geom[half] = elems
        panel_models(f'gate_{side}_post', {'body': 'accesscontrol:block/gate_body',
            'front_bottom': 'accesscontrol:block/gate_front_bottom', 'front_top': 'accesscontrol:block/gate_front_top',
            'scanner': 'accesscontrol:block/gate_scanner'}, geom)
        # An iron railing spans the outward half only when another lane is adjacent.
        # Bars mirror around the half's center, so either orientation lines up.
        link_x0, link_x1 = (0, 8) if side == 'left' else (8, 16)
        def bar(start, end, *hidden):
            e = box(start, end, '#fence')
            for face in hidden: del e['faces'][face]
            (x0_, y0_, z0_), (x1_, y1_, z1_) = start, end
            for face in e['faces']:
                if x1_ - x0_ > 1:  # Horizontal rail: turn the brushed highlight sideways.
                    e['faces'][face] |= {'uv': [0, 0, y1_ - y0_ if face in ('north', 'south') else z1_ - z0_, 8], 'rotation': 90}
                else:
                    e['faces'][face]['uv'] = [0, 0, 1, y1_ - y0_ if face not in ('up', 'down') else 1]
            return e
        bars = [link_x0 + 1.5, link_x0 + 5.5]
        panel_models(f'gate_{side}_link', {'fence': 'accesscontrol:block/gate_fence', 'body': 'accesscontrol:block/gate_body'}, {
            'lower': [bar([link_x0, 1.5, 7], [link_x1, 3.5, 9], 'east', 'west')]
                + [bar([x, 0, 7.5], [x + 1, 1.5, 8.5], 'up') for x in bars]
                + [bar([x, 3.5, 7.5], [x + 1, 16, 8.5], 'up', 'down') for x in bars],
            'upper': [bar([link_x0, 2, 7], [link_x1, 4, 9], 'east', 'west')]
                + [bar([x, 0, 7.5], [x + 1, 2, 8.5], 'up', 'down') for x in bars]})
        wing = Image.new('RGBA', (32, 32)); d = ImageDraw.Draw(wing)
        d.polygon([(0, 0), (31, 12), (26, 20), (0, 31)], fill='#f5cb50', outline='#bc8f29', width=1)
        d.line((3, 3, 27, 13), fill='#ffe9a4')
        if side == 'right': wing = wing.transpose(Image.Transpose.FLIP_LEFT_RIGHT)
        geom = {}
        for half, part in [('lower', 'bottom'), ('upper', 'top')]:
            im = Image.new('RGBA', (32, 32))
            im.paste(wing.crop((0, 8, 32, 32)) if half == 'lower' else wing.crop((0, 0, 32, 8)), (0, 0))
            texture(f'block/gate_{side}_wing_{part}', im)
            e = box([0 if side == 'left' else 8, 4 if half == 'lower' else 0, 7],
                    [8 if side == 'left' else 16, 16 if half == 'lower' else 4, 9], '#' + part)
            for face in ['north', 'south']: e['faces'][face]['uv'] = [0, 0, 16, 12 if half == 'lower' else 4]
            geom[half] = [e]
        panel_models(f'gate_{side}_wing', {'bottom': f'accesscontrol:block/gate_{side}_wing_bottom',
            'top': f'accesscontrol:block/gate_{side}_wing_top', 'panel': f'accesscontrol:block/gate_{side}_wing_bottom'}, geom)
    variants = {}
    for half, part in [('lower', 'bottom'), ('upper', 'top')]:
        model('block/gate_center_' + part, {'textures': {'particle': 'accesscontrol:block/gate_body'}, 'elements': []})
        for section in ['left', 'center', 'right']:
            for facing, rot in [('north', 0), ('east', 90), ('south', 180), ('west', 270)]:
                m = 'gate_center' if section == 'center' else f'gate_{section}_post'
                variants[f'facing={facing},half={half},part={section}'] = {'model': f'accesscontrol:block/{m}_{part}', 'y': rot}
    write_json(ASSETS / 'blockstates/subway_gate.json', {'variants': variants})
    icon = Image.new('RGBA', (32, 32)); d = ImageDraw.Draw(icon)
    for x in (2, 23):
        d.rectangle((x, 4, x + 6, 28), fill='#acb8bc', outline='#516572')
        d.rectangle((x + 1, 6, x + 5, 24), fill='#10202b')
        d.line((x + 2, 15, x + 4, 15), fill='#8bdeff')
    d.polygon([(9, 12), (15, 16), (9, 23)], fill='#f5cb50')
    d.polygon([(22, 12), (16, 16), (22, 23)], fill='#f5cb50')
    texture('item/subway_gate', icon)
    model('item/subway_gate', {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'accesscontrol:item/subway_gate'}})
    item('subway_gate')
    for name in ['glass_sliding_tech_door', 'industrial_sliding_door', 'subway_gate']:
        props = {'half': 'lower'} | ({'part': 'center'} if name == 'subway_gate' else {})
        write_json(DATA / 'loot_table/blocks' / (name + '.json'), {'type': 'minecraft:block', 'pools': [
            {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'accesscontrol:' + name}], 'conditions': [
                {'condition': 'minecraft:block_state_property', 'block': 'accesscontrol:' + name, 'properties': props},
                {'condition': 'minecraft:survives_explosion'}]}]})
    recipes = [
        ('glass_sliding_tech_door', ['GQG', 'GPG', 'GQG'], {'G': 'minecraft:glass', 'Q': 'minecraft:quartz', 'P': 'minecraft:piston'}),
        ('industrial_sliding_door', ['IGI', 'PDP', 'IGI'], {'I': 'minecraft:iron_ingot', 'G': 'minecraft:gold_ingot', 'P': 'minecraft:piston', 'D': 'accesscontrol:sliding_tech_door'}),
        ('subway_gate', ['RGR', 'PIP', 'III'], {'R': 'accesscontrol:card_reader', 'G': 'minecraft:gold_ingot', 'P': 'minecraft:piston', 'I': 'minecraft:iron_ingot'})]
    for name, pattern, key in recipes:
        write_json(DATA / 'recipe' / (name + '.json'), {'type': 'minecraft:crafting_shaped', 'category': 'redstone',
            'pattern': pattern, 'key': key, 'result': {'id': 'accesscontrol:' + name, 'count': 1}})
    tag = ROOT / 'data/minecraft/tags/block/mineable/pickaxe.json'
    data = json.loads(tag.read_text())
    for name, _, _ in recipes:
        if 'accesscontrol:' + name not in data['values']: data['values'].append('accesscontrol:' + name)
    write_json(tag, data)
    for lang, names in [('zh_cn', ['全玻璃科技移门', '工业气密科技移门', '地铁双翼闸机']),
                        ('en_us', ['Full-glass Sliding Tech Door', 'Industrial Pneumatic Sliding Door', 'Subway Flap Barrier'])]:
        path = ASSETS / f'lang/{lang}.json'; data = json.loads(path.read_text())
        for (name, _, _), label in zip(recipes, names): data['block.accesscontrol.' + name] = label
        write_json(path, data)


def make_biometrics():
    variants = {}
    for level in range(5):
        for status, color in enumerate(['#61e0d7', '#45f294', '#ff555e']):
            name = f'biometric_l{level}_s{status}' if level else f'biometric_s{status}'
            im = Image.new('RGBA', (32, 32), '#12272d'); d = ImageDraw.Draw(im)
            # Original fingerprint motif; cyan idle, green accepted, red denied.
            if level:
                # Card-required look: small sensor, level badge and card slot, trimmed in the card's color.
                tint = COLORS[level - 1]
                d.rectangle((0, 0, 31, 31), outline='#91bdc3', width=2)
                d.rectangle((3, 3, 28, 18), fill='#081920', outline=tint)
                for radius in (4, 8):
                    d.arc((9-radius//2, 9-radius//2, 9+radius//2, 9+radius//2), 165, 375, fill=color, width=1)
                for x, y0, y1 in [(5, 9, 13), (7, 9, 15), (9, 10, 16), (11, 9, 15), (13, 9, 13)]:
                    d.line((x, y0, x, y1), fill=color)
                d.text((15, 5), 'L' + str(level), fill=tint)
                d.rectangle((5, 21, 26, 23), fill='#050d12')
                d.line((6, 24, 25, 24), fill=tint)
            else:
                d.rectangle((0, 0, 31, 31), outline='#91bdc3', width=2)
                d.rectangle((3, 3, 28, 25), fill='#081920', outline='#335d69')
                for radius in (5, 9, 13, 17):
                    d.arc((16-radius//2, 14-radius//2, 16+radius//2, 14+radius//2), 165, 375, fill=color, width=1)
                d.line((9, 13, 9, 19), fill=color)
                d.line((12, 13, 12, 22), fill=color)
                d.line((15, 15, 15, 23), fill=color)
                d.line((18, 14, 18, 20), fill=color)
                d.line((21, 14, 21, 18), fill=color)
            d.rectangle((5, 28, 26, 29), fill=color)
            texture('block/' + name, im)
            elem = box([4, 3, 13], [12, 13, 16], '#body', '#front')
            elem['faces']['north']['uv'] = [0, 0, 16, 16]
            model('block/' + name, {'parent': 'minecraft:block/block', 'ambientocclusion': False,
                'textures': {'body': 'accesscontrol:block/reader_body', 'front': 'accesscontrol:block/' + name,
                             'particle': 'accesscontrol:block/reader_body'}, 'elements': [elem]})
            for facing, rotation in [('north', 0), ('east', 90), ('south', 180), ('west', 270)]:
                variants[f'clearance={level},facing={facing},status={status}'] = {'model': 'accesscontrol:block/' + name, 'y': rotation}
    write_json(ASSETS / 'blockstates/biometric_reader.json', {'variants': variants})
    model('block/biometric_reader', {'parent': 'accesscontrol:block/biometric_s0',
        'display': {'gui': {'rotation': [25, 225, 0], 'translation': [0, 0, 0], 'scale': [1.4, 1.4, 1.4]}}})
    item('biometric_reader', True)
    write_json(DATA / 'loot_table/blocks/biometric_reader.json', {'type': 'minecraft:block', 'pools': [
        {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'accesscontrol:biometric_reader'}],
         'conditions': [{'condition': 'minecraft:survives_explosion'}]}]})
    write_json(DATA / 'recipe/biometric_reader.json', {'type': 'minecraft:crafting_shaped', 'category': 'redstone',
        'pattern': ['QEQ', 'RCR', 'III'], 'key': {'Q': 'minecraft:quartz', 'E': 'minecraft:ender_pearl',
            'R': 'minecraft:redstone', 'C': 'accesscontrol:card_reader', 'I': 'minecraft:iron_ingot'},
        'result': {'id': 'accesscontrol:biometric_reader', 'count': 1}})
    tag = ROOT / 'data/minecraft/tags/block/mineable/pickaxe.json'
    data = json.loads(tag.read_text())
    if 'accesscontrol:biometric_reader' not in data['values']: data['values'].append('accesscontrol:biometric_reader')
    write_json(tag, data)
    zh = {
        'block.accesscontrol.biometric_reader': '生物识别门禁',
        'message.accesscontrol.config_rejected': '配置失败：请靠近门禁，并确认处于创造模式且拥有 OP 权限',
        'message.accesscontrol.empty_hands': '请腾空双手，再右键进行生物识别',
        'message.accesscontrol.bio_granted': '身份识别通过 · 欢迎通行',
        'message.accesscontrol.bio_denied': '验证未通过 · 您无权通行',
        'message.accesscontrol.bio_clearance': '身份已确认 · 需要 L%s 权限，请手持相应门禁卡',
        'message.accesscontrol.whitelist_saved': '生物识别白名单已保存，共 %s 人',
        'screen.accesscontrol.biometric_title': '生物识别门禁配置',
        'screen.accesscontrol.whitelist_hint': '点击玩家添加或移除；[+] 表示已授权',
        'screen.accesscontrol.whitelist_count': '白名单：%s / 64 人',
        'screen.accesscontrol.player_input': '在线玩家名或完整 UUID',
        'screen.accesscontrol.add': '添加',
        'screen.accesscontrol.invalid_player': '请选择在线玩家，或输入完整 UUID',
        'screen.accesscontrol.whitelist_full': '白名单最多允许 64 人',
    }
    en = dict(zip(zh, [
        'Biometric Reader',
        'Configuration rejected: stay nearby and use creative mode with OP permission',
        'Empty both hands to use biometric identification', 'Identity verified · Access granted',
        'Verification failed · You are not allowed through',
        'Identity confirmed · L%s clearance required, hold a matching access card', 'Biometric whitelist saved: %s player(s)',
        'Biometric Reader Configuration', 'Click a player to toggle; [+] means allowed', 'Allowed: %s / 64',
        'Online name or full UUID', 'Add', 'Select an online player or enter a full UUID', 'Maximum 64 allowed players']))
    for lang, additions in [('zh_cn', zh), ('en_us', en)]:
        path = ASSETS / f'lang/{lang}.json'; data = json.loads(path.read_text()); data.update(additions); write_json(path, data)


def make_teams_and_mask():
    im = Image.new('RGBA', (32, 32)); d = ImageDraw.Draw(im)
    d.line((4, 10, 2, 17, 6, 25), fill='#5c4c49', width=2)
    d.line((27, 10, 29, 17, 25, 25), fill='#5c4c49', width=2)
    d.polygon([(8, 3), (23, 3), (26, 9), (25, 24), (20, 29), (11, 29), (6, 24), (5, 9)], fill='#dfb49d', outline='#a97865')
    d.rectangle((8, 11, 12, 14), fill=(0, 0, 0, 0)); d.rectangle((19, 11, 23, 14), fill=(0, 0, 0, 0))
    d.line((7, 9, 12, 9), fill='#805b50'); d.line((19, 9, 24, 9), fill='#805b50')
    d.line((15, 13, 14, 19, 17, 19), fill='#bb8c75')
    d.line((12, 24, 20, 24), fill='#99685d'); d.line((11, 5, 20, 5), fill='#f2d2bd')
    texture('item/silicone_mask', im)
    model('item/silicone_mask', {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'accesscontrol:item/silicone_mask'}})
    item('silicone_mask')
    # Vanilla humanoid equipment UVs: only the face and narrow retaining straps.
    armor = Image.new('RGBA', (64, 32)); d = ImageDraw.Draw(armor)
    d.rectangle((8, 8, 15, 15), fill='#dfb49d')
    d.line((9, 8, 14, 8), fill='#eed0bb')
    for x in (9, 13): d.rectangle((x, 10, x + 1, 11), fill=(0, 0, 0, 0))
    d.point((12, 12), fill='#b88873'); d.line((10, 14, 13, 14), fill='#986a60')
    for x0,x1 in [(0,7),(16,23),(24,31)]: d.line((x0,12,x1,12), fill='#5b4944')
    texture('entity/equipment/humanoid/silicone_mask', armor)
    write_json(ASSETS / 'equipment/silicone_mask.json', {'layers': {'humanoid': [{'texture': 'accesscontrol:silicone_mask'}]}})
    write_json(DATA / 'recipe/silicone_mask.json', {'type': 'minecraft:crafting_shaped', 'category': 'equipment',
        'pattern': ['LSL', 'WPW', ' L '], 'key': {'L': 'minecraft:leather', 'S': 'minecraft:slime_ball',
            'W': 'minecraft:white_dye', 'P': 'minecraft:paper'}, 'result': {'id': 'accesscontrol:silicone_mask', 'count': 1}})
    zh = {
        'item.accesscontrol.silicone_mask': '硅胶人皮面具',
        'item.accesscontrol.access_card_master': '万能门禁卡',
        'message.accesscontrol.master_granted': '万能卡验证通过 · 欢迎通行',
        'subtitles.accesscontrol.voice_welcome': '门禁语音：“Welcome”',
        'subtitles.accesscontrol.voice_denied': '门禁语音：“Permission denied”',
        'subtitles.accesscontrol.voice_goodbye': '门禁语音：“Goodbye”',
        'subtitles.accesscontrol.voice_allowed': '门禁语音：“Access allowed”',
        'screen.accesscontrol.voice_label': '通过时播报的语音（点击可试听）：',
        'message.accesscontrol.whitelist_saved': '生物识别门禁设置已保存：%s 名玩家，%s 个队伍',
        'screen.accesscontrol.players_tab': '玩家白名单',
        'screen.accesscontrol.teams_tab': '队伍白名单',
        'screen.accesscontrol.teams_count': '已授权队伍：%s / 64',
        'screen.accesscontrol.team_input': '原版队伍内部名称',
        'screen.accesscontrol.invalid_team': '请先使用 /team 创建队伍，再选择或输入内部名称',
        'screen.accesscontrol.teams_full': '最多允许 64 个队伍',
        'screen.accesscontrol.rules_tab': '通行设置',
        'screen.accesscontrol.no_clearance': '无需权限',
        'screen.accesscontrol.clearance_label': '除白名单外，还需要的门禁卡权限：',
        'screen.accesscontrol.clearance_none': '白名单内的人员空手验证即可通行',
        'screen.accesscontrol.clearance_rule': '白名单内的人员还需手持 L%s 或更高级门禁卡',
        'screen.accesscontrol.mask_bypass': '可被人皮面具绕过',
        'screen.accesscontrol.mask_hint': '面具只能冒充身份，不能代替门禁卡',
    }
    en = dict(zip(zh, ['Silicone Skin Mask', 'Master Access Card', 'Master card accepted · Welcome',
        'Voice: "Welcome"', 'Voice: "Permission denied"',
        'Voice: "Goodbye"', 'Voice: "Access allowed"', 'Granted voice (click to preview):', 'Biometric reader saved: %s player(s), %s team(s)',
        'Players', 'Teams', 'Allowed teams: %s / 64',
        'Vanilla team internal name', 'Create a vanilla team first; use its internal name', 'Maximum 64 allowed teams',
        'Rules', 'None', 'Card clearance required besides the whitelist:', 'Whitelisted people pass with empty hands',
        'Whitelisted people must also hold an L%s+ card', 'Can be fooled by a skin mask',
        'A mask fakes identity only, never an access card']))
    for lang, additions in [('zh_cn',zh),('en_us',en)]:
        path=ASSETS/f'lang/{lang}.json'; data=json.loads(path.read_text()); data.update(additions); write_json(path,data)


def make_hotel():
    # Plain leaves with one brass inlay, a fluted strip and a tall pull bar. Columns 0-5 also
    # texture the door's narrow edges, so they stay free of detail.
    for name, base, groove, light, brass, shine, shadow in [
            ('ivory_hotel_door', (233, 228, 219), (211, 204, 193), (244, 241, 235), '#c6a268', '#ecd3a0', '#a99d8b'),
            ('walnut_hotel_door', (58, 44, 38), (42, 31, 27), (72, 55, 47), '#b8935a', '#e6c78d', '#231a17')]:
        rng = random.Random(7)
        im = Image.new('RGBA', (32, 64)); d = ImageDraw.Draw(im)
        for x in range(32):
            grain = rng.randrange(-2, 3) if name.startswith('ivory') else rng.randrange(-5, 6)
            for y in range(64):
                n = grain + rng.randrange(-1, 2)
                im.putpixel((x, y), tuple(v + n for v in base) + (255,))
        d.line((0, 0, 31, 0), fill=groove); d.line((0, 63, 31, 63), fill=groove)
        for x in (6, 8, 10):
            d.line((x, 1, x, 62), fill=groove); d.line((x + 1, 1, x + 1, 62), fill=light)
        d.line((13, 1, 13, 62), fill=brass)
        d.rectangle((26, 20, 27, 43), fill=brass); d.line((26, 20, 26, 43), fill=shine); d.line((28, 21, 28, 44), fill=shadow)
        d.rectangle((19, 15, 20, 16), fill=brass); d.point((19, 15), fill=shine)
        texture('block/' + name + '_top', im.crop((0, 0, 32, 32)))
        texture('block/' + name + '_bottom', im.crop((0, 32, 32, 64)))
        icon = Image.new('RGBA', (32, 32)); icon.alpha_composite(im.resize((14, 28), Image.Resampling.NEAREST), (9, 2))
        texture('item/' + name, icon)
        hinged_door(name)

    body = Image.new('RGBA', (32, 32), '#b8935a'); d = ImageDraw.Draw(body)
    for x in range(0, 32, 4): d.line((x, 0, x, 31), fill='#c8a46b')
    texture('block/room_reader_body', body)
    variants = {}
    for status, color in enumerate(['#f3e3bd', '#45f294', '#ff555e']):
        # 20x28 pixels of the sheet cover the 5x7 face: black glass, brass rim, card-and-waves mark.
        name = f'room_reader_s{status}'
        im = Image.new('RGBA', (32, 32), '#17151a'); d = ImageDraw.Draw(im)
        d.rectangle((0, 0, 19, 27), fill='#17151a', outline='#d0ab70')
        d.line((1, 1, 18, 1), fill='#2b2830')
        d.rectangle((5, 13, 14, 19), outline=color); d.line((6, 15, 13, 15), fill=color)
        d.line((8, 10, 11, 10), fill=color)
        d.line((7, 7, 12, 7), fill=color); d.point([(6, 8), (13, 8)], fill=color)
        d.line((6, 4, 13, 4), fill=color); d.point([(5, 5), (14, 5)], fill=color)
        d.rectangle((6, 23, 13, 24), fill=color)
        texture('block/' + name, im)
        elem = box([5.5, 4.5, 14.5], [10.5, 11.5, 16], '#body', '#front')
        elem['faces']['north']['uv'] = [0, 0, 10, 14]
        elem['faces']['north']['light_emission'] = 8 if status else 0
        model('block/' + name, {'parent': 'minecraft:block/block', 'ambientocclusion': False,
            'textures': {'body': 'accesscontrol:block/room_reader_body', 'front': 'accesscontrol:block/' + name,
                         'particle': 'accesscontrol:block/room_reader_body'}, 'elements': [elem]})
        for facing, rotation in [('north', 0), ('east', 90), ('south', 180), ('west', 270)]:
            variants[f'facing={facing},status={status}'] = {'model': 'accesscontrol:block/' + name, 'y': rotation}
    write_json(ASSETS / 'blockstates/room_reader.json', {'variants': variants})
    model('block/room_reader', {'parent': 'accesscontrol:block/room_reader_s0',
        'display': {'gui': {'rotation': [25, 225, 0], 'translation': [0, 0, 0], 'scale': [1.9, 1.9, 1.9]}}})
    item('room_reader', True)

    im = Image.new('RGBA', (32, 32)); d = ImageDraw.Draw(im)
    d.rounded_rectangle((2, 6, 29, 25), radius=2, fill='#f3ede1', outline='#b9ab93', width=1)
    d.rectangle((3, 20, 28, 22), fill='#c6a268'); d.line((3, 20, 28, 20), fill='#ecd3a0')
    d.ellipse((6, 9, 12, 15), outline='#a8854f', width=2)
    d.line((12, 12, 20, 12), fill='#a8854f', width=2)
    d.rectangle((17, 13, 17, 15), fill='#a8854f'); d.rectangle((20, 12, 20, 15), fill='#a8854f')
    texture('item/room_card', im)
    model('item/room_card', {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'accesscontrol:item/room_card'}})
    item('room_card')

    for name in ['room_reader', 'ivory_hotel_door', 'walnut_hotel_door']:
        conditions = [{'condition': 'minecraft:survives_explosion'}]
        if name != 'room_reader':
            conditions.insert(0, {'condition': 'minecraft:block_state_property', 'block': 'accesscontrol:' + name, 'properties': {'half': 'lower'}})
        write_json(DATA / 'loot_table/blocks' / (name + '.json'), {'type': 'minecraft:block', 'pools': [
            {'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': 'accesscontrol:' + name}], 'conditions': conditions}]})
    for name, pattern, key in [
            ('room_reader', ['GCG', 'GRG'], {'G': 'minecraft:gold_nugget', 'C': 'minecraft:copper_ingot', 'R': 'minecraft:redstone'}),
            ('ivory_hotel_door', ['WGW', 'WDW', 'WGW'], {'W': 'minecraft:birch_planks', 'G': 'minecraft:gold_nugget', 'D': 'minecraft:iron_door'}),
            ('walnut_hotel_door', ['WGW', 'WDW', 'WGW'], {'W': 'minecraft:dark_oak_planks', 'G': 'minecraft:gold_nugget', 'D': 'minecraft:iron_door'})]:
        write_json(DATA / 'recipe' / (name + '.json'), {'type': 'minecraft:crafting_shaped', 'category': 'redstone',
            'pattern': pattern, 'key': key, 'result': {'id': 'accesscontrol:' + name, 'count': 1}})
    tag = ROOT / 'data/minecraft/tags/block/mineable/pickaxe.json'
    data = json.loads(tag.read_text())
    data['values'] += [v for v in ('accesscontrol:room_reader', 'accesscontrol:ivory_hotel_door', 'accesscontrol:walnut_hotel_door') if v not in data['values']]
    write_json(tag, data)
    zh = {
        'block.accesscontrol.room_reader': '客房门禁',
        'block.accesscontrol.ivory_hotel_door': '雅白客房门',
        'block.accesscontrol.walnut_hotel_door': '深胡桃客房门',
        'item.accesscontrol.room_card': '空白房卡',
        'item.accesscontrol.room_card.bound': '%s 号房卡',
        'message.accesscontrol.room_granted': '房卡验证通过 · 请进',
        'message.accesscontrol.room_denied': '权限不足 · 请使用本房间的房卡',
        'message.accesscontrol.room_unset': '权限不足 · 该门禁尚未启用',
        'message.accesscontrol.room_saved': '门禁已设置为 %s 号房',
        'message.accesscontrol.room_bound': '房卡已绑定 %s 号房',
        'message.accesscontrol.room_card_used': '这张房卡已绑定 %s 号房，请使用空白房卡',
        'message.accesscontrol.room_set_first': '请先为这台门禁设置房间号，再绑定房卡',
        'screen.accesscontrol.room_title': '客房门禁设置',
        'screen.accesscontrol.room_label': '房间号（1–5 位数字）',
        'screen.accesscontrol.room_hint': '手持空白房卡潜行右键门禁，即可绑定',
    }
    en = dict(zip(zh, ['Guest Room Reader', 'Ivory Hotel Door', 'Walnut Hotel Door', 'Blank Room Card', 'Room %s Card',
        'Room card accepted · Please come in', "Access denied · Use this room's card", 'Access denied · Reader not in service yet',
        'Reader set to room %s', 'Card bound to room %s', 'This card already belongs to room %s, use a blank one',
        'Set a room number on this reader before binding cards', 'Guest Room Reader', 'Room number (1-5 digits)',
        'Sneak-use a blank card here to bind it']))
    for lang, additions in [('zh_cn', zh), ('en_us', en)]:
        path = ASSETS / f'lang/{lang}.json'; data = json.loads(path.read_text()); data.update(additions); write_json(path, data)


if __name__ == '__main__':
    make_cards(); make_readers(); make_doors(); make_data(); make_language(); make_sounds(); make_expansion(); make_biometrics(); make_teams_and_mask(); make_hotel()
    print('Generated textures, models, blockstates, recipes, loot, translations and sounds.')
