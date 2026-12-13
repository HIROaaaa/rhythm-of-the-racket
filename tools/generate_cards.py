"""Generate the pixel decks and parlor icons with Python 3 and Pillow. No font files required."""
from pathlib import Path
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1] / 'common/src/main/resources/assets/ballsports/textures'
for sub in ('card/poker', 'card/uno', 'item'):
    (ROOT / sub).mkdir(parents=True, exist_ok=True)

paper, ink, red, gold = '#fff8e7', '#172039', '#bc1836', '#e8ae42'
navy, wine, milk = '#282339', '#821e37', '#fffdf6'
glyphs = dict(zip('0123456789AJQKERO+', [
    '0e11131519110e','040c040404040e','0e11010204081f','1e01010e01011e','02060a121f0202',
    '1f10101e01011e','0610101e11110e','1f010204080808','0e11110e11110e','0e11110f01010c',
    '0e1111111f1111','0702020202120c','0e11111115120d','11121418141211',
    '1f10101e10101f','1e11111e141211','0e11111111110e','0004041f040400'
]))


def word(d, x, y, text, c, size=2, width=None):
    w = width or size
    x -= (6 * len(text) - 1) * w // 2
    for char in text:
        for j, row in enumerate(bytes.fromhex(glyphs[char])):
            for i in range(5):
                if row & (16 >> i):
                    a, b = x+i*w, y+j*size
                    d.rectangle((a, b, a+w-1, b+size-1), c)
        x += w*6


def pip(d, x, y, suit, c, s=1):
    rows = {'hearts': [0,54,127,127,62,28,8], 'diamonds': [8,28,62,127,62,28,8],
            'spades': [8,28,62,127,119,8,28], 'clubs': [28,28,8,127,119,8,28]}[suit]
    for j, row in enumerate(rows):
        for i in range(7):
            if row & (1 << i):
                a, b = x+(i-3)*s, y+(j-3)*s
                d.rectangle((a, b, a+s-1, b+s-1), c)


def fox(role, accent):
    # Cubic ears, split bangs, red lapels and the square obi clasp of the Taisho outfit.
    im = Image.new('RGBA', (64, 68))
    d = ImageDraw.Draw(im)
    box, poly = d.rectangle, d.polygon
    hair, light, shade, brown = '#f5ae36', '#ffe18a', '#c97729', '#673226'
    skin, blush = '#ffd5b3', '#f49883'
    poly([(4,64),(0,53),(0,38),(6,45),(8,35),(14,43),(19,59),(18,67)], hair, brown)
    poly([(1,41),(6,48),(8,40),(11,48),(6,55),(1,50)], light)
    box((12,16,51,54), brown)
    box((14,17,49,53), shade)
    for flip in (False, True):
        ear = Image.new('RGBA', im.size)
        e = ImageDraw.Draw(ear)
        e.polygon([(9,2),(13,2),(28,16),(13,23),(9,18)], hair, brown)
        e.polygon([(12,8),(22,17),(14,19)], '#ffeed0')
        e.polygon([(13,12),(18,16),(14,17)], '#ce9b88')
        e.polygon([(9,2),(13,2),(17,6),(10,8)], '#502936')
        im.alpha_composite(ear.transpose(Image.Transpose.FLIP_LEFT_RIGHT) if flip else ear)
    box((16,18,47,41), skin)
    box((17,40,46,41), '#efad8c')
    box((15,14,48,23), hair)
    box((17,14,46,16), light)
    for x, end in [(14,34),(18,26),(23,24),(28,29),(34,25),(40,28),(46,34)]:
        box((x,18,x+3,end), shade)
        box((x,18,x+2,end-2), hair)
        box((x,19,x+2,20), light)
    # Keep expressions readable when the court is reduced to half a card.
    for x in (20, 37):
        closed = role in ('red', 'back', 'Q') or (role in ('black', 'J') and x == 37)
        if closed:
            if role == 'red':
                for i in range(4):
                    u = x+2*i if x == 20 else x+6-2*i
                    box((u,28+i,u+1,29+i), '#54202a')
                    box((u,34-i,u+1,35-i), '#54202a')
            else:
                box((x-1,31,x+7,32), '#572033')
                box((x+1,29,x+5,31), '#572033')
                box((x+1,32,x+5,33), skin)
                box((x-2 if x==20 else x+7,30,x if x==20 else x+8,31), brown)
        else:
            box((x,29,x+6,34), milk)
            box((x+1,29,x+5,34), '#80152c')
            box((x+1,33,x+5,34), '#ef452d')
            box((x+2,30,x+4,32), '#42172b')
            box((x-1,29,x+7,30), '#4c2130')
            box((x+1,28,x+5,29), '#4c2130')
            box((x+1,30,x+2,31), milk)
            box((x+4,33,x+4,33), light)
        box((x-1,35,x+6,36), '#ff947b')
        for i in (0,3,6):
            d.line((x+i,35,x+i-1,37), '#ed7467')
    if role in ('Q','black'):
        d.line([(28,35),(30,37),(32,35),(34,37),(36,35)], '#932d36', 2)
    else:
        box((28,34,35,36), '#792035')
        box((29,37,34,38), '#792035')
        box((30,38,33,39), '#792035')
        box((30,36,33,38), '#ff7972')
        if role == 'J':
            box((29,34,30,35), milk)
    if role == 'red':
        box((18,34,21,36), '#fd816d')
        box((42,34,45,36), '#fd816d')
    poly([(10,46),(22,42),(42,42),(53,46),(59,64),(48,67),(13,67),(5,62)], wine, navy)
    for x in (10,45):
        box((x,47,x+8,59), '#c43732')
        box((x,57,x+8,58), gold)
        box((x-1,61,x+8,63), paper)
    box((20,42,43,67), paper)
    poly([(20,42),(26,42),(38,55),(33,55)], red)
    poly([(38,42),(43,42),(29,56),(24,56)], wine)
    for x in (14,44):
        box((x,33,x+5,48), hair)
        box((x,39,x+1,47), light)
        box((x+1,49,x+4,51), shade)
    box((18,55,45,61), navy)
    poly([(29,58),(34,58),(39,67),(33,67),(31,61),(29,67),(24,67)], ink)
    box((28,55,35,62), gold, brown)
    box((30,57,33,60), '#a95b22')
    box((29,56,32,56), milk)
    if role == 'K':
        poly([(20,14),(19,5),(26,9),(31,1),(37,9),(44,5),(43,14)], gold, brown)
        box((21,11,42,13), light)
        box((30,7,33,12), accent)
        box((55,34,57,67), gold, brown)
        poly([(56,23),(62,31),(56,39),(50,31)], gold,brown)
        box((54,29,58,33), accent)
    elif role == 'Q':
        for x, y in ((21,11),(26,9),(32,7),(38,9),(43,11)):
            d.ellipse((x-4,y-4,x+4,y+4), accent, gold)
            box((x-1,y-1,x+1,y+1), milk)
        box((55,41,56,62), '#35734a')
        poly([(55,54),(49,49),(54,49)], '#429a67')
        d.ellipse((49,32,62,45), wine, gold)
        box((52,35,59,41), red)
        box((54,36,57,38), blush)
    elif role == 'J':
        poly([(17,13),(23,6),(37,4),(44,12),(42,15)], accent, navy)
        box((18,12,45,14), gold)
        poly([(36,11),(42,1),(48,0),(43,6)], milk, brown)
        box((55,37,57,67), brown)
        poly([(56,22),(60,36),(56,42),(52,36)], '#cae3e2', navy)
        box((55,30,56,37), milk)
        box((52,41,59,43), red)
    elif role == 'black':
        poly([(52,58),(37,43),(44,37),(55,35),(63,41),(62,47)], navy, gold)
        for x in range(39,64,5):
            d.line((52,57,x,39+abs(52-x)//3), '#cfdae6')
        box((50,56,54,60), gold)
    elif role == 'red':
        poly([(39,47),(63,47),(58,54),(45,54)], red, brown)
        box((39,46,63,48), gold)
        box((49,54,53,58), gold)
        box((45,58,57,59), gold)
    if role != 'back':
        box((53,60,58,64), skin, brown)
    return im


def base(fill=paper):
    a = Image.new('RGBA',(96,144))
    d = ImageDraw.Draw(a)
    d.rounded_rectangle((0,0,95,143),6,fill,'#cbb997',2)
    return a,d


def mirror(a):
    a.paste(a.crop((0,0,96,72)).transpose(Image.Transpose.ROTATE_180),(0,72))


def poker():
    for suit, c, accent in [('hearts',red,'#cb3443'),('diamonds',red,'#e87326'),
                            ('spades',ink,'#394979'),('clubs',ink,'#147566')]:
        for n,rank in enumerate(['A','2','3','4','5','6','7','8','9','10','J','Q','K'],1):
            a,d=base()
            for x in (10,84):
                word(d,x,6,rank,c,2,1 if n==10 else 2)
                pip(d,x,29,suit,c,2)
            if n>10:
                d.rectangle((18,5,77,71),'#f9e7bc',accent,2)
                for y in range(9,70,8):
                    d.line((20,y,74,min(71,y+25)), '#f4d594')
                a.alpha_composite(fox(rank,accent),(16,4))
                pip(d,8,49,suit,c)
                pip(d,87,49,suit,c)
                d.line((16,71,79,71),accent,2)
            mirror(a)
            if n<=10:
                if n==1:
                    pip(d,46,70,suit,c,5)
                else:
                    ys={2:[31,111],3:[31,71,111],4:[31,111],5:[31,111],6:[31,71,111],
                        7:[31,71,111],8:[31,71,111],9:[26,56,86,116],10:[26,56,86,116]}[n]
                    for x in ([47] if n<4 else [29,65]):
                        for y in ys:
                            p=Image.new('RGBA',(16,16))
                            pip(ImageDraw.Draw(p),7,7,suit,c,2)
                            a.alpha_composite(p if y<=71 else p.transpose(Image.Transpose.ROTATE_180),(x-7,y-7))
                    for y in {5:[71],7:[51],8:[51,91],9:[71],10:[41,101]}.get(n,[]):
                        pip(d,47,y,suit,c,2)
            a.save(ROOT/f'card/poker/{suit}_{rank.lower()}.png')
    for role,c,edge in [('red',red,gold),('black',ink,'#9baccb')]:
        a,d=base()
        for i,ch in enumerate('JOKER'):
            word(d,10,7+16*i,ch,c)
        a=a.transpose(Image.Transpose.ROTATE_180)
        d=ImageDraw.Draw(a)
        for i,ch in enumerate('JOKER'):
            word(d,10,7+16*i,ch,c)
        d.rounded_rectangle((18,9,77,134),21,c,edge,3)
        d.ellipse((22,30,73,81),edge)
        for y in (19,124):
            for x in (32,47,62):
                pip(d,x,y,'diamonds',paper)
        a.alpha_composite(fox(role,c).resize((64,68),0),(16,39))
        a.save(ROOT/f'card/poker/joker_{role}.png')
        a,d=base()
        d.rounded_rectangle((4,4,91,139),4,c)
        for y in range(6,72,8):
            for x in range(8,90,8):
                d.polygon([(x,y),(x+4,y+4),(x,y+8),(x-4,y+4)],None,edge)
        d.rectangle((10,10,85,71),None,paper)
        d.rounded_rectangle((16,11,79,85),25,c,edge,2)
        a.alpha_composite(fox('back',c).resize((53,56),0),(21,14))
        mirror(a)
        a.save(ROOT/('card/poker/back_'+('blue' if role=='black' else 'red')+'.png'))


def symbol(d,x,y,num,c,size):
    if num == 'skip':
        r=4*size
        d.ellipse((x-r,y-r,x+r,y+r),None,c,size)
        d.line((x-r*2//3,y+r*2//3,x+r*2//3,y-r*2//3),c,size)
    elif num=='reverse':
        for sign in (1,-1):
            d.polygon([(x+sign*i*size,y+sign*(j-1)*size) for i,j in
                       [(-4,-2),(1,-2),(1,-4),(4,-1),(1,1),(1,0),(-4,0)]],c)
    else:
        word(d,x,y-7*size//2,num,c,size)


def uno():
    colors=['#b61a37','#f8be22','#087251','#1957ba']
    for index,name in enumerate(('red','yellow','green','blue','wild')):
        bg=ink if index==4 else colors[index]
        fg=ink if index==1 else milk
        for num in (['wild','+4','back'] if name=='wild' else list('0123456789')+['skip','reverse','+2']):
            a,d=base()
            d.rounded_rectangle((4,4,91,139),5,bg)
            if index<4:
                # One to four bars identify the suit without relying on hue.
                for j in range(index+1):
                    d.rectangle((11+j*5,30,13+j*5,35),fg)
            if num not in ('back','wild'):
                symbol(d,19,18,num,fg,2)
            mirror(a)
            d.polygon([(7,50),(67,31),(88,44),(88,94),(28,113),(7,100)],milk if index<4 else navy,fg,2)
            if index<4:
                symbol(d,48,72,num,bg,5 if num in ('+2','reverse') else 6)
                if num in ('6','9'):
                    d.rectangle((33,96,61,98),bg)
            else:
                for i,color in enumerate(colors):
                    x,y=48,72
                    d.polygon([(x+dx,y+dy) for dx,dy in [(0,-34),(30,0),(0,34),(-30,0),(0,-34)][i:i+2]]+[(x,y)],color,milk,2)
                if num=='+4':
                    d.rectangle((23,54,72,89),ink)
                    word(d,48,60,'+4',ink,4)
                    word(d,47,57,'+4',milk,4)
                if num=='back':
                    d.rounded_rectangle((5,5,90,138),4,ink)
                    for y in range(15,130,12):
                        for x in range(18,83,12):
                            pip(d,x,y,'diamonds',colors[(x//12+y//12)%4])
                    d.polygon([(48,32),(82,72),(48,112),(14,72)],ink,gold,2)
                    for j,color in enumerate(colors):
                        pip(d,47,47+16*j,'diamonds',color,2)
                    for j in (7,12):
                        d.rounded_rectangle((j,j,95-j,143-j),6,None,gold if j==7 else milk,2)
            key=num if index==4 else name+'_'+num
            a.save(ROOT/('card/uno/'+key.replace('+','plus_')+'.png'))


def icons():
    for room in (False,True):
        a=Image.new('RGBA',(32,32))
        d=ImageDraw.Draw(a)
        d.rectangle((5,13,26,27),'#713b29',ink,2)
        if room:
            d.polygon([(0,14),(15,2),(31,14),(31,16),(0,16)],wine,ink)
            d.line((1,14,30,14),gold,2)
            d.rectangle((7,17,24,26),gold)
            d.rectangle((12,17,19,27),ink)
            pip(d,15,10,'diamonds',paper)
        else:
            d.rectangle((10,18,21,28), (0,0,0,0))
            d.polygon([(1,12),(6,5),(25,5),(30,12),(30,20),(1,20)],'#106250',ink,2)
            d.line((2,17,29,17),gold,2)
            d.rectangle((12,6,20,15),paper)
            pip(d,16,10,'hearts',red)
        a.save(ROOT/('item/card_'+('parlor' if room else 'table')+'.png'))
    grain=Image.new('RGB',(64,64))
    for x in range(64):
        for y in range(64):
            grain.putpixel((x,y),(255-((x*11+y*37+x*y*31)%15),)*3)
    grain.save(ROOT/'card/grain.png')


if __name__ == '__main__':
    poker()
    uno()
    icons()
