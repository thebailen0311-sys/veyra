"""Draws the small icon of every module into assets/halcyon/icons/m, one stroke file each, and a sheet to look at."""
import os, re, sys
OUT = 'src/client/resources/assets/halcyon/icons/m/'
def O(x, y, r):
    k = r * .5523
    return f'M{x} {y-r} C{x+k:.2f} {y-r} {x+r} {y-k:.2f} {x+r} {y} C{x+r} {y+k:.2f} {x+k:.2f} {y+r} {x} {y+r} C{x-k:.2f} {y+r} {x-r} {y+k:.2f} {x-r} {y} C{x-r} {y-k:.2f} {x-k:.2f} {y-r} {x} {y-r} Z'
MAN = O(12, 5.5, 2.5)
CRYSTAL = 'M12 3 L18 9 L12 21 L6 9 Z M6 9 L18 9 M12 3 L12 9'
MACE = 'M13 4 L20 4 L20 11 L13 11 Z M13 11 L4 20'
CART = 'M3 8 L5 16 L19 16 L21 8 Z ' + O(8, 19, 1.5) + ' ' + O(16, 19, 1.5)
TOTEM = 'M8 4 L16 4 L16 10 L14 10 L14 20 L10 20 L10 10 L8 10 Z M8 13 L4 11 M16 13 L20 11'
SWORD = 'M20 4 L9 15 M20 4 L20 8 L12 16 M20 4 L16 4 L8 12 M6 12 L12 18 M8.5 15.5 L4 20'
FLAME = 'M12 3 C13 7 18 9 18 14 C18 18 15 21 12 21 C9 21 6 18 6 14 C6 11 8 10 9 7 C10 9 11 9 12 3 Z'
BODY3 = 'M12 3 L20 7.5 L20 16.5 L12 21 L4 16.5 L4 7.5 Z M4 7.5 L12 12 L20 7.5 M12 12 L12 21'
I = {
 'Trigger Bot': O(12,12,7) + ' M12 2 L12 7 M12 17 L12 22 M2 12 L7 12 M17 12 L22 12',
 'Aim Assist': O(12,12,9) + ' ' + O(12,12,4.5) + ' ' + O(12,12,.6),
 'Spear Aim': 'M4 20 L15 9 M13 5 L20 4 L19 11 Z',
 'Rotations': 'M19 8 C17 4.5 13.5 3.5 10 4.5 C6 5.6 4 9 4.5 13 M5 16 C7 19.5 10.5 20.5 14 19.5 C18 18.4 20 15 19.5 11 M19.5 3.5 L19 8 L14.5 7.5 M4.5 20.5 L5 16 L9.5 16.5',
 'Mace Bot': 'M5 9 L19 9 L19 19 L5 19 Z M12 9 L12 4 M9.5 13 L9.5 14.5 M14.5 13 L14.5 14.5 M2 12.5 L2 16 M22 12.5 L22 16',
 'Auto Rocket Mace': 'M12 2.5 C16 6 16.5 11 15.5 15 L8.5 15 C7.5 11 8 6 12 2.5 Z M8.5 12 L5 16 L8.5 17 M15.5 12 L19 16 L15.5 17 M12 18 L12 21.5',
 'Shield Breaker': 'M12 3 L19.5 5.5 C19.5 12 17.5 18 12 21 C6.5 18 4.5 12 4.5 5.5 Z M13 6 L10 11 L14 13 L11 17.5',
 'Attribute Swap': 'M4 8 L19 8 M15 4 L19 8 L15 12 M20 16 L5 16 M9 12 L5 16 L9 20',
 'Auto Mace': MACE + ' M16.5 1.5 L16.5 1.6 M22.5 7.5 L22.5 7.6',
 'Lunge Macro': 'M3 12 L17 12 M13 7 L20 12 L13 17 M3 7 L8 7 M3 17 L8 17',
 'Sprint Reset': 'M4 14 L4 20 L20 20 L20 16 L13 13 L11 6 L4 6 Z M4 14 L11 14',
 'Jump Reset': 'M12 17 L12 4 M6.5 9.5 L12 4 L17.5 9.5 M5 21 L19 21',
 'Crossbow Cart': CART + ' M12 2 L12 8 M9.5 5.5 L12 8 L14.5 5.5',
 'Instant Cart': CART + ' M13 1.5 L10 5 L14 5 L11 8.5',
 'Hit Crystal': CRYSTAL,
 'Auto Crystal': 'M12 2 L17 7 L12 16 L7 7 Z M4 20 L20 20 M4 16.5 L4 20 M20 16.5 L20 20',
 'Anchor Macro': 'M4 5 L20 5 L20 19 L4 19 Z ' + O(12,12,3.5) + ' M4 9 L8 9 M16 9 L20 9 M4 15 L8 15 M16 15 L20 15',
 'Auto Totem': TOTEM,
 'Inventory Totem': 'M4 4 L20 4 L20 20 L4 20 Z M12 7.5 L12 16.5 M9 10.5 L15 10.5',
 'Auto Heal': 'M12 20 C5 15.5 3 12 3 8.8 C3 6 5 4.2 7.5 4.2 C9.5 4.2 11 5.2 12 7 C13 5.2 14.5 4.2 16.5 4.2 C19 4.2 21 6 21 8.8 C21 12 19 15.5 12 20 Z',
 'Sparring Bot': SWORD,
 '2D ESP': 'M4 8 L4 4 L8 4 M16 4 L20 4 L20 8 M20 16 L20 20 L16 20 M8 20 L4 20 L4 16 ' + O(12,9.5,2.2) + ' M8.5 17 C8.5 13.5 15.5 13.5 15.5 17',
 '3D ESP': BODY3,
 'Block ESP': 'M4 4 L20 4 L20 20 L4 20 Z M4 12 L20 12 M12 4 L12 12 M8 12 L8 20 M16 12 L16 20',
 'Tracers': 'M12 21 L4 5 M12 21 L12 3 M12 21 L20 5',
 'Name Tags': 'M3 7 L21 7 L21 17 L3 17 Z M7 12 L13 12 M16.5 12 L17 12',
 'Hitboxes': 'M7 3 L17 3 L17 21 L7 21 Z M7 7 L17 7',
 'Target Mark': 'M12 3 L21 12 L12 21 L3 12 Z M12 8.5 L15.5 12 L12 15.5 L8.5 12 Z',
 'Hand Shader': 'M7 12 L7 6 M10.3 11 L10.3 4 M13.6 11 L13.6 4.5 M17 12.5 L17 7 M7 12 L5 10.5 M7 12 C7 18 8.5 20.5 12 20.5 C15.5 20.5 17 18 17 12.5',
 'Armour Shader': 'M8 4 L4 6.5 L5.5 11 L7.5 10.3 L7.5 20 L16.5 20 L16.5 10.3 L18.5 11 L20 6.5 L16 4 C15 6.3 9 6.3 8 4 Z',
 'Bloom': O(12,12,3.8) + ' M12 2.5 L12 5 M12 19 L12 21.5 M2.5 12 L5 12 M19 12 L21.5 12 M5.3 5.3 L7 7 M17 17 L18.7 18.7 M18.7 5.3 L17 7 M7 17 L5.3 18.7',
 'Flames': FLAME,
 'Hit Burst': 'M12 2.5 L14 9 L20.5 6 L16.5 12 L21.5 16 L14.8 15.5 L12 21.5 L9.2 15.5 L2.5 16 L7.5 12 L3.5 6 L10 9 Z',
 'Damage Numbers': 'M5 8 L8 5.5 L8 18.5 M13 8 C13 4.5 19 4.5 19 8 C19 11 13 14 13 18.5 L19 18.5',
 'Finisher': 'M13.5 2.5 L5.5 13.5 L11 13.5 L10 21.5 L18.5 10 L13 10 Z',
 'Jump Rings': 'M12 3 L12 11 M9 6 L12 3 L15 6 M12 13 C17 13 21 14.8 21 17 C21 19.2 17 21 12 21 C7 21 3 19.2 3 17 C3 14.8 7 13 12 13 Z',
 'Motion Trail': 'M3 17 C8 17 8 7 13 7 C16 7 17 9 21 9 M3 21 C10 21 10 12 14 12 C17 12 18 13.5 21 13.5',
 'Projectile Trails': O(17,7,3.5) + ' M14 10 L4 20 M12 7 L6 13 M17 12 L11 18',
 'Pearl Preview': 'M3 18 C6 6 14 4 19 14 M15.5 13 L19.3 15 L21 11 ' + O(4,19.5,.6),
 'Slam Wave': 'M12 2.5 L12 11 M8.5 8 L12 11.5 L15.5 8 M6 15.5 C9 13.5 15 13.5 18 15.5 M3 20 C8 16.5 16 16.5 21 20',
 'Air Particles': O(6,7,1.6) + ' ' + O(16,5,1.2) + ' ' + O(12,13,2) + ' ' + O(19,14.5,1.5) + ' ' + O(6.5,18.5,1.3) + ' ' + O(16,20,.9),
 'Custom Sky': 'M7 18 C3.5 18 2.5 13 6.5 12 C6.5 6.5 14 5.5 15.5 10.5 C20.5 10 21.5 18 17 18 Z',
 'Fog': 'M4 7 L20 7 M7 11 L21 11 M3 15 L16 15 M8 19 L19 19',
 'Moods': 'M12 3 L13.8 9 L20 11 L13.8 13 L12 19 L10.2 13 L4 11 L10.2 9 Z M19 17 L19 21 M17 19 L21 19',
 'Time of Day': O(12,12,9) + ' M12 7 L12 12 L15.5 14.5',
 'World Colours': 'M12 3 C15.5 8 18.5 11 18.5 14.5 C18.5 18.5 15.5 21 12 21 C8.5 21 5.5 18.5 5.5 14.5 C5.5 11 8.5 8 12 3 Z M9 15 C9 17 10.5 18 12 18',
 'World Look': O(12,12,9) + ' M3 12 L21 12 M12 3 C7 8 7 16 12 21 C17 16 17 8 12 3',
 'Aura': MAN + ' M8 20 C8 11 16 11 16 20 M4 18 C2.5 11 5 6 7 4.5 M20 18 C21.5 11 19 6 17 4.5',
 'Cape': 'M8 4 L16 4 L19.5 20 C16 18 14 21.5 12 19.5 C10 21.5 8 18 4.5 20 Z',
 'Demon Tail': 'M4 4 C4 16 16 8 17 17 M13.5 16 L17.5 21 L20.5 15.5 Z',
 'Emotes': O(12,12,9) + ' M8.5 9.5 L8.5 10 M15.5 9.5 L15.5 10 M7.5 14 C9.5 17.5 14.5 17.5 16.5 14',
 'Halo': 'M12 3 C16.5 3 20 4.3 20 6 C20 7.7 16.5 9 12 9 C7.5 9 4 7.7 4 6 C4 4.3 7.5 3 12 3 Z M8 21 C6 15 8.5 12.5 12 12.5 C15.5 12.5 18 15 16 21',
 'Headwear': 'M4 18 L3 7 L8.5 11.5 L12 5 L15.5 11.5 L21 7 L20 18 Z',
 'Walk Style': MAN + ' M12 8 L11.5 14 L7 20.5 M11.5 14 L15.5 20.5 M12 9.5 L7.5 12.5 M12 9.5 L16.5 12.5',
 'Wings': 'M12 8 C9 3 5 3 2.5 5 C3 11 6 13 8 13.5 C7 16 9.5 18 12 18 C14.5 18 17 16 16 13.5 C18 13 21 11 21.5 5 C19 3 15 3 12 8 Z',
 'Array List': 'M9 5 L20 5 M12 10 L20 10 M7 15 L20 15 M14 20 L20 20',
 'Watermark': 'M4 5 L10 5 L13 17 L12 21 Z M20 5 L16 5 L13.5 13',
 'Notifications': 'M6 17 L6 11 C6 3 18 3 18 11 L18 17 L20 17.5 L4 17.5 Z M10 20.5 L14 20.5',
 'Crosshair': 'M12 3 L12 9 M12 15 L12 21 M3 12 L9 12 M15 12 L21 12',
 'Frosted Glass': 'M12 2.5 L12 21.5 M3.8 7.2 L20.2 16.8 M20.2 7.2 L3.8 16.8 M9.5 4 L12 6.5 L14.5 4 M9.5 20 L12 17.5 L14.5 20',
 'Keystrokes': 'M8.5 3 L15.5 3 L15.5 10 L8.5 10 Z M2 12.5 L8 12.5 L8 19 L2 19 Z M9.5 12.5 L14.5 12.5 L14.5 19 L9.5 19 Z M16 12.5 L22 12.5 L22 19 L16 19 Z',
 'Region': O(12,9.5,2.5) + ' M12 21.5 C7 15.5 5 13 5 9.5 C5 5.5 8 2.8 12 2.8 C16 2.8 19 5.5 19 9.5 C19 13 17 15.5 12 21.5 Z',
 'Latency': 'M4 19 L4 16 M9.3 19 L9.3 12.5 M14.6 19 L14.6 8.5 M20 19 L20 4.5',
 'FPS': 'M4 18 C1.5 10 6 4.5 12 4.5 C18 4.5 22.5 10 20 18 M12 15 L16 9.5',
 'TPS': 'M3 12 L8 12 L10.5 5 L14 19 L16.5 12 L21 12',
 'Clock': O(12,12,9) + ' M12 7 L12 12 L8.5 14',
 'Combo': 'M4 6 L10 12 L4 18 M12 6 L18 12 L12 18',
 'Effects': 'M9.5 3 L14.5 3 M10.5 3 L10.5 9 L5 18 C4.5 20 5.5 21 7 21 L17 21 C18.5 21 19.5 20 19 18 L13.5 9 L13.5 3 M7.5 15 L16.5 15',
 'Hotkeys': 'M3 6 L21 6 L21 18 L3 18 Z M7 10 L7 10.1 M11 10 L11 10.1 M15 10 L15 10.1 M8 14 L16 14',
 'Supplies': 'M4 8 L20 8 L20 20 L4 20 Z M7 8 L9 4 L15 4 L17 8 M10 13 L14 13',
 'Spar Score': 'M7 4 L17 4 L17 10 C17 13.5 15 15 12 15 C9 15 7 13.5 7 10 Z M7 6 L3.5 6 C3.5 10 5 11 7 11 M17 6 L20.5 6 C20.5 10 19 11 17 11 M12 15 L12 20 M8 20.5 L16 20.5',
 'Target': MAN + ' M6 20 C6 10.5 18 10.5 18 20 Z',
 'Background Limit': 'M4 4 L16 4 L16 13 L4 13 Z M8 13 L8 20 L20 20 L20 9 L16 9',
 'Entity Limits': O(8,8,2.5) + ' M3.5 17 C3.5 11.5 12.5 11.5 12.5 17 M15 6 L21 12 M21 6 L15 12',
 'Particle Limits': O(7,7,2) + ' ' + O(17,8,1.6) + ' ' + O(8,16,1.6) + ' M14 18.5 L21 18.5',
 'Smart Detail': 'M13 3 L5 13.5 L11 13.5 L10 21 L19 10 L13 10 Z M19 3 L19 6 M17.5 4.5 L20.5 4.5',
}
def slug(n): return re.sub('[^a-z0-9]', '', n.lower())
if __name__ == '__main__':
    os.makedirs(OUT, exist_ok=True)
    for n, p in I.items():
        open(OUT + slug(n) + '.svg', 'w', newline='\n').write('<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="1.9" stroke-linecap="round" stroke-linejoin="round">\n  <path d="' + p + '"/>\n</svg>\n')
    from PIL import Image, ImageDraw
    S = 4; C = 11; Z = 96; img = Image.new('RGB', (C * Z, (len(I) + C - 1) // C * Z), (12, 12, 13)); d = ImageDraw.Draw(img)
    for i, (n, p) in enumerate(I.items()):
        ox, oy = i % C * Z + 18, i // C * Z + 8; t = re.findall(r'[MLHVCZ]|-?\d*\.?\d+', p); k = 0; mode = 'M'; cur = start = (0, 0); f = 2.6
        def line(a, b): d.line([(ox + a[0] * f, oy + a[1] * f), (ox + b[0] * f, oy + b[1] * f)], fill=(240, 240, 244), width=5)
        while k < len(t):
            if t[k].isalpha():
                mode = t[k]; k += 1
                if mode == 'Z': line(cur, start); cur = start; continue
            if mode == 'C':
                q = [float(x) for x in t[k:k + 6]]; k += 6; a = cur
                for s in range(1, 13):
                    u = s / 12; v = 1 - u; b = tuple(v**3 * cur[e] + 3 * v * v * u * q[e] + 3 * v * u * u * q[2 + e] + u**3 * q[4 + e] for e in (0, 1)); line(a, b); a = b
                cur = (q[4], q[5]); continue
            pt = (float(t[k]), float(t[k + 1])); k += 2
            if mode == 'M': start = pt
            else: line(cur, pt)
            cur = pt
        d.text((ox - 14, oy + 70), n[:15], fill=(140, 140, 150))
    img.save('build/icons.png')
