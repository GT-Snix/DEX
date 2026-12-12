"""Draws DEX's README pixel sprites (all original) as crisp SVGs. Run: python3 tools/pixel.py"""
import os
PAL = {'K': '#222222', 'R': '#B8322A', 'A': '#E0A830', 'C': '#F0E8D8', 'B': '#2E86AD',
       'L': '#A8E0F5', 'G': '#8A8478', 'W': '#FFFFFF', 'D': '#7A4A22'}
SPRITES = {
 'folder': ["................", ".KKKKK..........", "KAAAAAK.........", "KAAAAAAKKKKKKK..", "KAAAAAAAAAAAAAK.",
            "KKKKKKKKKKKKKKKK", "KCCCCCCCCCCCCCCK", "KCCCKKKKKCCCCCCK", "KCCCKBBBBKCCCCCK", "KCCCKBKKBBKCCCCK",
            "KCCCKBKCKBKCCCCK", "KCCCKBKKBBKCCCCK", "KCCCKBBBBKCCCCCK", "KCCCKKKKKCCCCCCK", "KCCCCCCCCCCCCCCK", ".KKKKKKKKKKKKKK."],
 'device': [".KKKKKKKKKKKKKK.", ".KRRRRRRRRRRRRK.", ".KRLRRRRRRRRRRK.", ".KRRKKKKKKKKRRK.", ".KRRKCCCCCCKRRK.",
            ".KRRKCBBCCCKRRK.", ".KRRKCBCBCCKRRK.", ".KRRKCBBCCCKRRK.", ".KRRKCCCCCCKRRK.", ".KRRKKKKKKKKRRK.",
            ".KRRRRRRRRRRRRK.", ".KRKKKRRRRRKKRK.", ".KRRRRRRRRKAKRK.", ".KRRRRRRRRRKRRK.", ".KRRRRRRRRRRRRK.", ".KKKKKKKKKKKKKK."],
 'search': ["................", "....KKKK........", "..KKLLLLKK......", ".KLLWWLLLLK.....", ".KLWLLLLLLK.....",
            "KLLLLLLLLLLK....", "KLLLLLLLLLLK....", "KLLLLLLLLLLK....", ".KLLLLLLLLK.....", ".KLLLLLLLLK.....",
            "..KKLLLLKKK.....", "....KKKK.KDK....", ".........KDDK...", "..........KDDK..", "...........KDDK.", "............KK.."],
 'lock': ["................", ".....KKKKKK.....", "....KGGGGGGK....", "...KGK....KGK...", "...KGK....KGK...",
          "...KGK....KGK...", ".KKKKKKKKKKKKKK.", ".KAAAAAAAAAAAAK.", ".KAAAAAKKAAAAAK.", ".KAAAAKKKKAAAAK.",
          ".KAAAAAKKAAAAAK.", ".KAAAAAKKAAAAAK.", ".KAAAAAAAAAAAAK.", ".KAAAAAAAAAAAAK.", ".KKKKKKKKKKKKKK.", "................"],
 'broom': ["...........KK...", "..........KDK...", ".........KDK....", "........KDK.....", ".......KDK......",
           "......KDK.......", ".....KKKK.......", "....KAAAAK......", "...KAAAAAAK.....", "..KAKAKAKAK..L..",
           ".KAKAKAKAK......", "KAKAKAKAK.......", "KKKKKKKKK.......", "................", "................", "................"],
 'trash': ["......KKKK......", "......K..K......", "..KKKKKKKKKKKK..", ".KGGGGGGGGGGGGK.", ".KKKKKKKKKKKKKK.",
           "..KCCCCCCCCCCK..", "..KCGCCGCCGCCK..", "..KCGCCGCCGCCK..", "..KCGCCGCCGCCK..", "..KCGCCGCCGCCK..",
           "..KCGCCGCCGCCK..", "..KCGCCGCCGCCK..", "..KCCCCCCCCCCK..", "...KKKKKKKKKK...", "................", "................"],
 'key': ["................", "................", "..KKKK..........", ".KAAAAK.........", "KAAKKAAK........",
         "KAK..KAKKKKKKKK.", "KAK..KAAAAAAAAAK", "KAAKKAAKKKAKKAK.", ".KAAAAK...KK.KK.", "..KKKK..........",
         "................", "................", "................", "................", "................", "................"],
}
out = os.path.join(os.path.dirname(__file__), '..', 'docs', 'pixel')
os.makedirs(out, exist_ok=True)
for name, rows in SPRITES.items():
    assert len(rows) == 16 and all(len(r) == 16 for r in rows), (name, [len(r) for r in rows])
    px = ''.join(f'<rect x="{x}" y="{y}" width="1" height="1" fill="{PAL[c]}"/>'
                 for y, r in enumerate(rows) for x, c in enumerate(r) if c != '.')
    with open(os.path.join(out, f'{name}.svg'), 'w') as f:
        f.write(f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 16 16" width="48" height="48" shape-rendering="crispEdges">{px}</svg>\n')
print('wrote', len(SPRITES), 'sprites')
