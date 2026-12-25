def lum(h):
    h=h.lstrip('#'); r,g,b=[int(h[i:i+2],16)/255 for i in (0,2,4)]
    def f(c): return c/12.92 if c<=0.04045 else ((c+0.055)/1.055)**2.4
    return 0.2126*f(r)+0.7152*f(g)+0.0722*f(b)
def cr(a,b):
    x,y=sorted([lum(a),lum(b)], reverse=True); return (x+0.05)/(y+0.05)
pairs={
 'light normal title/bg':('#073B32','#E3F2ED'), 'light normal body/bg':('#143F36','#E3F2ED'),
 'light watch title/bg':('#5C3900','#FFF1D2'), 'light watch body/bg':('#4A2E00','#FFF1D2'),
 'light critical title/bg':('#7F1D1D','#FFE7E2'), 'light critical body/bg':('#5A1A17','#FFE7E2'),
 'light secondary/background':('#3E5861','#F4F7F8'), 'light secondary/surface':('#3E5861','#FFFFFF'),
 'light primary/background':('#00695C','#F4F7F8'), 'light onPrimary/primary':('#FFFFFF','#00695C'),
 'light error/background':('#B3261E','#F4F7F8'),
 'dark normal title/bg':('#C4F4E9','#11332D'), 'dark normal body/bg':('#D8F1EC','#11332D'),
 'dark watch title/bg':('#FFE0A3','#382A07'), 'dark watch body/bg':('#FFEDC8','#382A07'),
 'dark critical title/bg':('#FFDAD6','#451712'), 'dark critical body/bg':('#FFE8E4','#451712'),
 'dark secondary/background':('#B8CCCF','#0B1215'), 'dark secondary/surface':('#B8CCCF','#121D21'),
 'dark primary/background':('#7ED9C8','#0B1215'), 'dark onPrimary/primary':('#002E28','#7ED9C8'),
 'dark error/background':('#FFB4AB','#0B1215'),
 'high contrast white/black':('#FFFFFF','#000000'), 'high contrast yellow/black':('#FFD60A','#000000'), 'high contrast black/yellow':('#000000','#FFD60A'),
}
for k,(a,b) in pairs.items(): print(f'{cr(a,b):5.2f}  {k}')
print('MIN', min(cr(a,b) for a,b in pairs.values()))
