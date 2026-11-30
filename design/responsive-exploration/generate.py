from xml.sax.saxutils import escape
from pathlib import Path
import base64

ROOT = Path(__file__).resolve().parents[2]
OUT = Path(__file__).resolve().parent
BG='#0b1110'; APP='#101816'; CARD='#18221f'; PANEL='#1c2925'; LINE='#63716b'; DIM='#93a29b'; TEXT='#e7efea'; TEAL='#62c9aa'; TEAL_D='#245c4b'; PURPLE='#b68cff'; ORANGE='#e6a35a'
parts=[]
def add(s): parts.append(s)
def rect(x,y,w,h,fill,rx=0,stroke='none',sw=1): add(f'<rect x="{x}" y="{y}" width="{w}" height="{h}" rx="{rx}" fill="{fill}" stroke="{stroke}" stroke-width="{sw}"/>')
def line(x1,y1,x2,y2,color=LINE,sw=1): add(f'<path d="M{x1} {y1}H{x2}" stroke="{color}" stroke-width="{sw}"/>')
def text(x,y,s,size=14,color=TEXT,weight=400,anchor='start',spacing=0): add(f'<text x="{x}" y="{y}" font-family="Inter,Arial,sans-serif" font-size="{size}" font-weight="{weight}" fill="{color}" text-anchor="{anchor}" letter-spacing="{spacing}">{escape(str(s))}</text>')
def circle(x,y,r,fill,stroke='none',sw=1): add(f'<circle cx="{x}" cy="{y}" r="{r}" fill="{fill}" stroke="{stroke}" stroke-width="{sw}"/>')
def pill(x,y,w,label,active=False,small=False):
    h=28 if small else 36
    rect(x,y,w,h,TEAL if active else CARD,h/2,TEAL if active else LINE,1)
    text(x+w/2,y+h/2+(4 if small else 5),label,11 if small else 13,BG if active else TEAL,650,'middle')
def label(x,y,s,size=12,color=DIM,weight=500): text(x,y,s,size,color,weight)
def button(x,y,w,s,active=False): pill(x,y,w,s,active,True)
def circle_note(x,y,label_,active=False,octave=False,r=12):
    fill=TEAL if active else (TEAL_D if octave else CARD); fg=BG if active else TEXT
    circle(x,y,r,fill,TEAL if active else LINE,1.2); text(x,y+4,str(label_),r*0.82,fg,700,'middle')
def app_head(w, y=0, compact=False, vertical=False, selected="TAB"):
    if vertical:
        rect(0,0,52,414,APP,0)
        selected_nav={'TAB':'Tab','SCALES':'Scales','CHORDS':'Chords'}.get(selected)
        nav=[('Listen','◉','L'),('Tab','', 'T\nA\nB'),('Chords','♫','C\nH\nO\nR\nD\nS'),('Scales','⌘','S\nC\nA\nL\nE\nS')]
        for i,(lab,icon,vertical_label) in enumerate(nav):
            yy=70+i*82
            active=lab==selected_nav
            if active: rect(5,yy-18,42,62,TEAL_D,12)
            if icon: text(26,yy,icon,15,TEAL if active else DIM,700,'middle')
            lines=vertical_label.split('\n')
            start_y=yy+(12 if icon else -((len(lines)-1)*6)/2)
            for j,ch in enumerate(lines): text(26,start_y+j*12,ch,8,TEAL if active else DIM,700,'middle')
        start=64
    else:
        start=0
        navY=0
        rect(0,0,w,42 if compact else 54,APP,12)
        tabs=['Tab editor','Scales','Chords']
        selected_index={'TAB':0,'SCALES':1,'CHORDS':2}[selected]
        if compact:
            tab_w=(w-16)/3
            for i,t in enumerate(tabs):
                text(8+i*tab_w+tab_w/2,25,t,12,TEAL if i==selected_index else DIM,650,'middle')
                if i==selected_index: rect(8+i*tab_w,38,tab_w,3,TEAL,1)
        else:
            tab_w=w/3
            for i,t in enumerate(tabs):
                text(i*tab_w+tab_w/2,33,t,14,TEAL if i==selected_index else DIM,650,'middle')
                if i==selected_index: rect(i*tab_w,50,tab_w,3,TEAL,1)
    ytop=48 if compact else 62
    if vertical: ytop=12
    # action / playback strip
    x=start+10; h=34 if compact else 40
    if vertical:
        # Keep editing mode visible in the compact landscape phone transport row,
        # immediately after playback controls and before BPM.
        actions=[(30,'New',False),(36,'Open',False),(36,'Paste',False),(34,'Save',False),(23,'↶',False),(23,'↷',False),(30,'▶',True),(24,'■',False),(42,'Edit',False)]
    elif compact:
        actions=[(26,'New',False),(34,'Open',False),(30,'Paste',False),(22,'↶',False),(22,'↷',False),(28,'▶',True),(36,'Edit',False)]
    else:
        actions=[(62,'New',False),(64,'Open',False),(64,'Paste',False),(98,'Save editable',False),(86,'MusicXML',False),(34,'↶',False),(34,'↷',False),(68,'▶ Play',True),(44,'■',False)]
    for ww,lab,act in actions:
        pill(x,ytop,ww,lab,act,True); x+=ww+6
    bpmw=62 if compact else 78
    rect(w-bpmw-12,ytop,bpmw,h,CARD,7,LINE,1); label(w-bpmw-6,ytop+11,'BPM',9,DIM); text(w-bpmw/2-12,ytop+25,'120',14,TEXT,600,'middle')
    return ytop+h+8, start

def draw_tab_board(x,y,w,h,systems=1,compact=False,string_gap=32):
    rect(x,y,w,h,CARD,12)
    board_pad=12; label(x+board_pad,y+18,'US · B  ◦  Drag to move',10,TEAL,600)
    # Tablature geometry is fixed by device class. Extra viewport height creates
    # room for additional systems; it never stretches a system's string spacing.
    sy=y+24; gap=8; system_h=5*string_gap+18
    sequence = [
        [(5,2,1),(4,3,2),(3,0,3),(3,1,4),(3,3,5),(3,3,6),(3,1,7),(3,0,8),(2,0,9)],
        [(3,7,1),(2,7,2),(1,8,3),(2,7,4),(1,5,5),(0,5,6),(1,5,7),(2,7,8)],
        [(5,0,1),(4,2,2),(3,2,3),(2,0,4),(1,1,5),(0,0,6),(1,3,7),(2,2,8),(3,0,9)],
        [(4,3,1),(3,2,2),(2,0,3),(1,1,4),(0,0,5),(1,3,6),(2,2,7),(3,0,8)],
        [(5,3,1),(4,2,2),(3,0,3),(2,2,4),(1,3,5),(0,2,6),(1,0,7),(2,0,8)],
    ]
    for si in range(systems):
        yy=sy+si*(system_h+gap); rect(x+8,yy,w-16,system_h,PANEL,8)
        string_top=yy+8
        xs=x+46; xe=x+w-14
        for idx,name in enumerate(['e','B','G','D','A','E']):
            yl=string_top+idx*string_gap; line(xs,yl,xe,yl,LINE,1.2); text(x+22,yl+4,name,10,TEXT,600,'middle')
            if idx==0: # fret ticks
                for k in range(1,9):
                    xx=xs+(xe-xs)*k/9; add(f'<path d="M{xx} {yl-5}v5" stroke="{LINE}" stroke-width=".7"/>')
        frets=sequence[si % len(sequence)]
        for k,(string,fr,col) in enumerate(frets):
            xx=xs+(xe-xs)*(col+0.5)/10; yy2=string_top+string*string_gap
            circle_note(xx,yy2,str(fr),active=(si==0 and k==2),r=8 if compact else 10)
        # playhead
        px=xs+(xe-xs)*.43
        add(f'<path d="M{px} {string_top-7}V{string_top+5*string_gap+7}" stroke="{TEAL}" stroke-width="1.5"/>')
    return

def draw_fretboard(x,y,w,h,scale=False,compact=False,string_gap=32,chord_name='Dm'):
    rect(x,y,w,h,CARD,12)
    pad=26; top=y+max(20,(h-5*string_gap)/2); bot=top+5*string_gap; left=x+pad; right=x+w-12
    for i in range(6):
        yy=top+i*(bot-top)/5; line(left,yy,right,yy,LINE,1.1); text(x+13,yy+4,['e','B','G','D','A','E'][i],10,TEXT,600,'middle')
    for f in range(0,13):
        xx=left+(right-left)*f/12
        add(f'<path d="M{xx} {top-8}V{bot+4}" stroke="{LINE}" stroke-width="{1.5 if f==0 else 0.8}"/>')
        text(xx,top-12,str(f),9,DIM,500,'middle')
    if scale:
        names=['C','C♯','D','D♯','E','F','F♯','G','G♯','A','A♯','B']
        string_midi=[64,59,55,50,45,40] # e B G D A E, standard tuning
        diatonic={0,2,4,5,7,9,11}
        octave_start=48 # C3: A string, fret 3
        for s,open_midi in enumerate(string_midi):
            for f in range(13):
                midi=open_midi+f; pitch=midi%12
                if pitch not in diatonic: continue
                n=names[pitch]; in_octave=octave_start <= midi < octave_start+12
                xx=left+(right-left)*f/12; yy=top+s*(bot-top)/5
                circle_note(xx,yy,n,active=(in_octave and pitch==0),octave=in_octave and pitch!=0,r=8 if compact else 10)
    else:
        # Open voicings are given low-to-high as E A D G B e.
        # Board rows are displayed high e through low E, top to bottom.
        chord_notes = {'Am': [(0,0),(1,1),(2,2),(3,2),(4,0),(5,0)]}.get(chord_name, [(0,1),(1,3),(2,2),(3,0)])
        for s,fr in chord_notes:
            xx=left+(right-left)*fr/12; yy=top+s*(bot-top)/5; circle_note(xx,yy,str(fr),active=(s==4),r=10 if compact else 13)
        if chord_name == 'Dm':
            for s,mark in [(4,'×'),(5,'×')]: text(left+(right-left)*.12,top+s*(bot-top)/5+4,mark,15,ORANGE,700,'middle')

def chord_card_grid(x,y,w,h,voicing):
    # Compact, editable six-string / five-fret mini diagram.
    vals=voicing.split(); frets=[None if v.lower()=='x' else int(v) for v in vals]
    active=[f for f in frets if f and f>0]; start=1 if not active or min(active)<=3 else min(active)
    for i in range(6): add(f'<path d="M{x+i*w/5} {y}V{y+h}" stroke="{LINE}" stroke-width=".8"/>')
    for i in range(5): line(x,y+i*h/4,x+w,y+i*h/4,LINE,1.1 if i==0 else .8)
    for i,f in enumerate(frets):
        xx=x+i*w/5
        if f is None:
            text(xx,y-3,'×',7,ORANGE,700,'middle')
        elif f==0:
            circle(xx,y-3,2.3,'none',TEAL,.8)
        else:
            yy=y+(min(4,max(1,f-start+1))-.5)*h/4
            circle(xx,yy,3.6,TEAL)

def chord_cards(x,y,w,h,compact=False):
    rows=[('OPEN · Dm','× × 0 2 3 1'),('BARRE · fret 5','5 5 7 7 6 5'),('BARRE · fret 10','10 12 12 10 10 10')]
    cardh=(h-10*(len(rows)-1))/len(rows)
    for i,(title,frets) in enumerate(rows):
        yy=y+i*(cardh+10); rect(x,yy,w,cardh,CARD,10,LINE,.8); label(x+12,yy+18,title,11,TEAL,700)
        # miniature fingering grid
        gx=x+12; gy=yy+26; gw=min(86,w*.29); gh=max(34,cardh-34)
        for j in range(5):
            xx=gx+gw*j/4; add(f'<path d="M{xx} {gy}V{gy+gh}" stroke="{LINE}" stroke-width=".8"/>')
        for j in range(4): line(gx,gy+gh*j/3,gx+gw,gy+gh*j/3,LINE,.8)
        for px,py,n in [(1,1,'1'),(2,2,'2'),(3,1,'3')]: circle_note(gx+gw*px/4,gy+gh*py/3,n,r=5 if compact else 6)
        label(x+gw+24,yy+cardh*.58,frets,12,TEXT,650)

def screen(w,h,device,view):
    global parts
    parts=[]
    if device.startswith('Desktop'):
        screenshot={'TAB':'tab','SCALES':'scales','CHORDS':'chords'}[view]
        image=base64.b64encode((ROOT / 'docs' / 'screenshots'/f'{screenshot}.jpg').read_bytes()).decode('ascii')
        return f'<image x="0" y="0" width="{w}" height="{h}" preserveAspectRatio="none" href="data:image/jpeg;base64,{image}"/>'
    rect(0,0,w,h,BG,22)
    desktop=device.startswith('Desktop')
    tablet_land=device=='Tablet · landscape'
    vertical=device=='Phone · landscape'
    portrait=device in ('Phone · portrait','Tablet · portrait')
    compact=vertical or device=='Phone · portrait'
    # One immutable six-string spacing per device class, shared across every view.
    string_gap=19 if device.startswith('Phone') else 30 if device.startswith('Tablet') else 32
    content_y,start=app_head(w,compact=compact,vertical=vertical,selected=view)
    left=56 if vertical else 12; right=w-12; cw=right-left
    # content extents
    bottom=h-14
    if view=='TAB':
        if desktop:
            # main split
            main_y=content_y; main_h=bottom-main_y
            board_w=cw*.70
            draw_tab_board(left,main_y,board_w,main_h,systems=5,compact=False,string_gap=string_gap)
            # right selected note/editor panel
            px=left+board_w+10; pw=right-px; rect(px,main_y,pw,main_h,CARD,12)
            label(px+14,main_y+22,'SELECTED NOTE',10,TEAL,700,); text(px+14,main_y+48,'D string · fret 5',15,TEXT,650)
            button(px+14,main_y+64,78,'↓ Move'); button(px+98,main_y+64,78,'↑ Move')
            label(px+14,main_y+124,'Duration',10,DIM,600); pill(px+14,main_y+134,pw-28,'♩  Quarter  ▾',False,True)
            line(px+14,main_y+184,px+pw-14,main_y+184,CARD,1)
            label(px+14,main_y+207,'Fret range',10,TEAL,700); text(px+14,main_y+232,'0  —  12',14,TEXT,600)
            label(px+14,main_y+265,'Bar · repeat · edit',10,DIM,600)
            button(px+14,main_y+278,76,'Bar line'); button(px+95,main_y+278,77,'Repeat')
            label(px+14,main_y+main_h-26,'Drag ↑↓ to change string · ←→ to change fret',10,DIM,500)
        elif device=='Phone · landscape':
            # app_head already has transport/file actions; avoid a second toolbar.
            main_y=content_y; main_h=bottom-main_y
            draw_tab_board(left,main_y,cw,main_h,systems=2,compact=True,string_gap=string_gap)
        elif tablet_land:
            main_y=content_y; main_h=bottom-main_y; board_w=cw*.70
            draw_tab_board(left,main_y,board_w,main_h,systems=3,compact=True,string_gap=string_gap)
            px=left+board_w+10; pw=right-px; rect(px,main_y,pw,main_h,CARD,12)
            label(px+12,main_y+20,'SELECTED NOTE',9,TEAL,700); text(px+12,main_y+43,'D string · fret 5',13,TEXT,650)
            button(px+12,main_y+54,66,'↓ Move'); button(px+82,main_y+54,66,'↑ Move')
            label(px+12,main_y+104,'Duration',9,DIM,600); pill(px+12,main_y+112,pw-24,'♩ Quarter  ▾',False,True)
            label(px+12,main_y+160,'Fret range  0 — 12',10,TEXT,600); button(px+12,main_y+174,68,'Bar line'); button(px+84,main_y+174,68,'Repeat')
        else:
            # portrait: compact file strip and readable systems in a scrollable board
            tool_y=content_y
            board_y=tool_y; reserve=0 if device=='Phone · portrait' else 70
            board_view_h=min(bottom-board_y-reserve, 520 if device=='Phone · portrait' else 990)
            systems=5 if device=='Tablet · portrait' else 4
            draw_tab_board(left,board_y,cw,board_view_h,systems=systems,compact=True,string_gap=string_gap)
            if device!='Phone · portrait':
                rect(left,bottom-reserve+8,cw,reserve-8,CARD,12)
                label(left+14,bottom-reserve+27,'Selected: D · 5   ·   ♩ Quarter',11,TEAL,650)
                button(left+14,bottom-reserve+34,70,'Delete')
    elif view=='SCALES':
        if desktop:
            rowy=content_y
            label(left,rowy+20,'SCALE EXPLORER  ·  Find the shape across your fretboard',15,TEXT,650)
            pill(right-170,rowy,78,'C  ▾',False,True); pill(right-84,rowy,72,'Major ▾',False,True)
            main_y=rowy+34
            # Full-width, six-string board. Keep scale notes and diatonic chords
            # on one compact horizontal band beneath it, as in the live desktop UI.
            draw_fretboard(left,main_y,cw,430,scale=True,string_gap=string_gap)
            line(left,main_y+438,right,main_y+438,CARD,1)
            rect(left,main_y+450,320,76,CARD,10); label(left+14,main_y+470,'SCALE NOTES',10,TEAL,700)
            text(left+14,main_y+500,'C Major  ·  C · D · E · F · G · A · B',12,TEXT,500)
            px=left+338; label(px,main_y+470,'CHORDS IN THIS SCALE',10,TEAL,700)
            text(px,main_y+491,'Select a chord to see playable shapes',13,TEXT,650)
            for i,c in enumerate(['C','Dm','Em','F','G','Am','Bdim']):
                pill(px+i*68,main_y+500,60,c,c=='C',True)
        elif device=='Phone · landscape':
            top=content_y; pill(left,top,54,'C  ▾',False,True); pill(left+60,top,70,'Major ▾',False,True); label(left+144,top+19,'C major · C D E F G A B',11,TEXT,550)
            draw_fretboard(left,top+36,cw,bottom-(top+36),scale=True,compact=True,string_gap=string_gap)
        elif tablet_land:
            top=content_y; pill(left,top,58,'C  ▾',False,True); pill(left+64,top,76,'Major ▾',False,True); label(left+150,top+19,'C major · 3 connected positions',11,TEXT,550)
            board_y=top+34; bh=(bottom-board_y-32)/3
            for i in range(3):
                label(left+8,board_y+i*(bh+6)+12,f'POSITION {i+1}  ·  FRET {i*5}–{i*5+4}',8,TEAL,700)
                draw_fretboard(left,board_y+i*(bh+6),cw,bh,scale=True,compact=True,string_gap=string_gap)
        else:
            top=content_y; pill(left,top,56,'C  ▾',False,True); pill(left+62,top,76,'Major ▾',False,True)
            if device=='Tablet · portrait':
                label(left+150,top+18,'C major · C D E F G A B',12,TEXT,550); board_y=top+34; slot=(bottom-board_y-58)/3
                for i in range(3):
                    label(left+8,board_y+i*(slot+6)+10,f'POSITION {i+1}  ·  FRET {i*5}–{i*5+4}',8,TEAL,700)
                    draw_fretboard(left,board_y+i*(slot+6),cw,slot,scale=True,compact=True,string_gap=string_gap)
                rect(left,bottom-30,cw,26,CARD,8); label(left+10,bottom-13,'I C   ii Dm   iii Em   IV F   V G   vi Am   vii° Bdim',10,TEAL,600)
            else:
                label(left+150,top+18,'C major · C D E F G A B',11,TEXT,550)
                board_y=top+30; board_h=5*string_gap+42
                draw_fretboard(left,board_y,cw,board_h,scale=True,compact=True,string_gap=string_gap)
                notes_y=board_y+board_h+10
                rect(left,notes_y,cw,42,CARD,9); label(left+10,notes_y+15,'SCALE NOTES',8,TEAL,700)
                text(left+10,notes_y+32,'C · D · E · F · G · A · B',11,TEXT,500)
                chords_y=notes_y+50; label(left,chords_y+10,'CHORDS IN THIS SCALE',8,TEAL,700)
                for i,c in enumerate(['C','Dm','Em','F','G','Am','Bdim']):
                    col=i%4; row=i//4
                    pill(left+col*49,chords_y+16+row*31,44,c,c=='Dm',True)
                shape_y=chords_y+84
                label(left,shape_y+9,'DM · PLAYABLE SHAPES',8,TEAL,700)
                chord_cards(left,shape_y+16,cw,bottom-(shape_y+16),compact=True)
    else: # CHORDS
        if desktop:
            main_y=content_y; main_h=bottom-main_y
            # Match the analyzer's workflow: chord recognition first, then the
            # editable six-string builder, with voicings below in a horizontal row.
            rect(left,main_y,cw,126,CARD,12); label(left+14,main_y+20,'GUESS CHORD',10,TEAL,700)
            pill(left+14,main_y+32,80,'Listen',True,True); pill(left+102,main_y+32,150,'Input: Default ▾',False,True)
            text(left+264,main_y+52,'Stopped  ·  FFT pitch candidates',11,DIM,500)
            text(left+14,main_y+83,'Am',17,TEXT,700); text(left+64,main_y+83,'A · C · E  ·  confidence 0.92',12,TEAL,600)
            # Editable name + fretboard uses the same 32 px string gap as all
            # other desktop views and keeps the six strings visibly equal.
            row_y=main_y+138; board_w=cw*.62; draw_fretboard(left,row_y,board_w,315,scale=False,string_gap=string_gap,chord_name='Am')
            label(left+14,row_y+294,'Am  ·  A C E',12,TEAL,700)
            px=left+board_w+12; pw=right-px; rect(px,row_y,pw,315,CARD,12)
            label(px+14,row_y+22,'CHORD LOOKUP',10,TEAL,700)
            rect(px+14,row_y+31,pw-28,42,BG,7,LINE,1); text(px+26,row_y+57,'Am',15,TEXT,650)
            text(px+14,row_y+95,'A minor  ·  A C E',13,TEXT,650)
            label(px+14,row_y+125,'NOTES',9,DIM,600); text(px+14,row_y+147,'A  ·  C  ·  E',12,TEAL,600)
            label(left,row_y+335,'PLAYABLE VOICINGS',10,TEAL,700)
            voicing_y=row_y+345; card_w=(cw-20)/3
            rows=[('OPEN','x 0 2 2 1 0'),('OPEN · A STRING','x 0 7 5 5 5'),('BARRE · 5','5 7 7 5 5 5')]
            for i,(title,fingering) in enumerate(rows):
                xx=left+i*(card_w+10); rect(xx,voicing_y,card_w,116,CARD,10,LINE,.8)
                label(xx+12,voicing_y+20,title,10,TEAL,700); chord_card_grid(xx+12,voicing_y+30,94,70,fingering)
                text(xx+118,voicing_y+65,fingering,12,TEXT,650)
        elif device=='Phone · landscape':
            main_y=content_y; boardw=cw*.53; draw_fretboard(left,main_y,boardw,bottom-main_y,scale=False,compact=True,string_gap=string_gap)
            px=left+boardw+8; pw=right-px; label(px,main_y+15,'CHORD',9,TEAL,700); rect(px,main_y+22,pw,30,BG,6,LINE,1); text(px+9,main_y+42,'Dm',12,TEXT,650); label(px,main_y+68,'D · F · A',10,DIM,500); chord_cards(px,main_y+78,pw,bottom-main_y-78,compact=True)
        elif tablet_land:
            main_y=content_y; main_h=bottom-main_y; boardw=cw*.43; draw_fretboard(left,main_y,boardw,main_h,scale=False,compact=True,string_gap=string_gap)
            px=left+boardw+10; pw=right-px; rect(px,main_y,pw,main_h,CARD,12)
            label(px+12,main_y+18,'CHORD LOOKUP',9,TEAL,700); rect(px+12,main_y+24,pw-24,30,BG,6,LINE,.8); text(px+22,main_y+44,'Dm',12,TEXT,650)
            label(px+12,main_y+68,'D minor  ·  D F A',10,TEXT,600); chord_cards(px+12,main_y+78,pw-24,main_h-88,compact=True)
        else:
            boardh=(bottom-content_y)*.53; draw_fretboard(left,content_y,cw,boardh,scale=False,compact=True,string_gap=string_gap)
            px=left; yy=content_y+boardh+8; pw=cw
            rect(px,yy,pw,bottom-yy,CARD,12); label(px+12,yy+18,'Dm  ·  D F A',12,TEXT,650); chord_cards(px+10,yy+26,pw-20,bottom-yy-34,compact=True)
    return ''.join(parts)

# Design sheet: desktop left, phone upper right, tablet lower right.
forms=[
 ('DESKTOP · 1381 × 1314',1381,1314,72),
 ('PHONE LANDSCAPE · 896 × 414',896,414,72),
 ('PHONE PORTRAIT · 393 × 852',393,852,72),
 ('TABLET LANDSCAPE · 1280 × 800',1280,800,72),
 ('TABLET PORTRAIT · 834 × 1194',834,1194,72),
]
# Position each device class as a distinct block; do not intermingle repeated mockups.
margin=48; viewgap=34; labelh=72; rowgap=72
desktop_x=margin; desktop_y=margin
phone_x=desktop_x+3*(1381+viewgap)+72; phone_y=margin
tablet_x=phone_x; tablet_y=phone_y+labelh+414+rowgap+852+rowgap
phone_portrait_y=phone_y+labelh+414+rowgap
tablet_portrait_y=tablet_y+labelh+800+rowgap
positions={
 'DESKTOP · 1381 × 1314':(desktop_x,desktop_y),
 'PHONE LANDSCAPE · 896 × 414':(phone_x,phone_y),
 'PHONE PORTRAIT · 393 × 852':(phone_x,phone_portrait_y),
 'TABLET LANDSCAPE · 1280 × 800':(tablet_x,tablet_y),
 'TABLET PORTRAIT · 834 × 1194':(tablet_x,tablet_portrait_y),
}
maxw=1381; right_edge=tablet_x+3*(1280+viewgap); bottom_edge=tablet_portrait_y+labelh+1194
totalw=right_edge+margin; totalh=bottom_edge+margin
# One import group, organized in three unmistakable device-class regions.
parts=[]; rect(0,0,totalw,totalh,'#e4e7e5',0); sheet=[parts.pop()]
for section,x,y,title in [
 ('desktop',desktop_x,desktop_y,'DESKTOP · faithful to the desktop app'),
 ('phone',phone_x,phone_y,'PHONE · landscape and portrait'),
 ('tablet',tablet_x,tablet_y,'TABLET · landscape and portrait'),
]:
    text(x,y+24,title,24,'#165f4d',750,spacing=.7); sheet.append(parts.pop())
for form,w,h,_ in forms:
    x,y=positions[form]; device=('Desktop · desktop' if form.startswith('DESKTOP') else 'Phone · landscape' if form.startswith('PHONE LANDSCAPE') else 'Phone · portrait' if form.startswith('PHONE PORTRAIT') else 'Tablet · landscape' if form.startswith('TABLET LANDSCAPE') else 'Tablet · portrait')
    for i,view in enumerate(['TAB','SCALES','CHORDS']):
        xx=x+i*(w+viewgap); yy=y+labelh
        text(xx,yy-10,view,15,'#165f4d',750,spacing=.9); heading=parts.pop()
        svg=screen(w,h,device,view)
        sheet.append(heading+f'<g id="{form.lower().replace(" ","-")}-{view.lower()}" transform="translate({xx},{yy})">{svg}</g>')
svg=f'<svg xmlns="http://www.w3.org/2000/svg" width="{totalw}" height="{totalh}" viewBox="0 0 {totalw} {totalh}"><defs><filter id="shadow" x="-10%" y="-10%" width="120%" height="120%"><feDropShadow dx="0" dy="5" stdDeviation="8" flood-opacity=".16"/></filter></defs>'+''.join(sheet)+'</svg>'
(OUT/'TablatureAnalyzer-UX-exploration-v2.svg').write_text(svg)
print(f'Wrote {OUT}/TablatureAnalyzer-UX-exploration-v2.svg ({totalw} × {totalh}, 15 editable screen groups)')

# Export a focused, easy-to-review sheet for each device/orientation. Keeping
# these separate makes the very wide desktop screens and narrow portrait phones
# practical to inspect in a browser without changing the overview composition.
for form, w, h, _ in forms:
    device=('Desktop · desktop' if form.startswith('DESKTOP') else
            'Phone · landscape' if form.startswith('PHONE LANDSCAPE') else
            'Phone · portrait' if form.startswith('PHONE PORTRAIT') else
            'Tablet · landscape' if form.startswith('TABLET LANDSCAPE') else
            'Tablet · portrait')
    margin=32; gap=24; label_h=42
    sheet_w=margin*2 + 3*w + 2*gap
    sheet_h=margin*2 + label_h + h
    export=[]
    export.append(f'<rect width="{sheet_w}" height="{sheet_h}" fill="#e4e7e5"/>')
    for i, view in enumerate(['TAB','SCALES','CHORDS']):
        xx=margin+i*(w+gap); yy=margin+label_h
        export.append(f'<text x="{xx}" y="{margin+22}" font-family="Inter,Arial,sans-serif" font-size="16" font-weight="750" fill="#165f4d" letter-spacing=".8">{view}</text>')
        export.append(f'<g transform="translate({xx},{yy})">{screen(w,h,device,view)}</g>')
    name=form.lower().replace(' · ','-').replace(' × ','x').replace(' ','-')
    target=OUT/f'{name}.svg'
    target.write_text(f'<svg xmlns="http://www.w3.org/2000/svg" width="{sheet_w}" height="{sheet_h}" viewBox="0 0 {sheet_w} {sheet_h}">'+''.join(export)+'</svg>')
    print(f'Wrote {target} ({sheet_w} × {sheet_h})')
