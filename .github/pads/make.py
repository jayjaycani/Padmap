#!/usr/bin/env python3
"""Tạo kịch bản cho các tay cầm ảo nhiều hãng (lệnh uinput của Android) để thử PadMap nhận đúng nút."""
import json
def pad(fn, name, vid, pid, keys, axes, face, l1, r1, l2, rx, bus="bluetooth", teach=False, guard=False, fc=False):
    """axes: {mã: (min, max)}; face: mã nút dưới/phải/trái/trên; l2: ('abs', mã, max) hoặc ('key', mã); rx: (mã, giá trị đẩy sang phải, giá trị giữa)"""
    o=[{"id":1,"command":"register","name":name,"vid":vid,"pid":pid,"bus":bus,
        "configuration":[{"type":100,"data":[1,3]},{"type":101,"data":keys},{"type":103,"data":sorted(axes)}],
        "abs_info":[{"code":c,"info":{"value":(0 if lo<0 or c in trig else (lo+hi+1)//2),"minimum":lo,"maximum":hi,"fuzz":0,"flat":0,"resolution":0}} for c,(lo,hi) in sorted(axes.items()) for trig in [TRIG.get(fn,())]]}]
    t=0
    def at(ms, ev):
        nonlocal t
        if ms>t: o.append({"id":1,"command":"delay","duration":ms-t}); t=ms
        o.append({"id":1,"command":"inject","events":ev+[0,0,0]})
    def key(ms,c,hold): at(ms,[1,c,1]); at(ms+hold,[1,c,0])
    down,right,left,top=face
    if guard: # bài rời game khi đang giữ khóa một nút
        key(6500,left,80); o.append({"id":1,"command":"delay","duration":9000}); open(fn+'.json','w').write('\n'.join(json.dumps(x) for x in o)+'\n'); return
    if teach: # bài dạy lại nút: bấm một nút, bóp một cò, rồi bấm nút vừa dạy
        key(6500,down,100); at(9000,[3,l2[1],l2[2]]); at(9200,[3,l2[1],0]); key(13500,right,100)
        o.append({"id":1,"command":"delay","duration":2500}); open(fn+'.json','w').write('\n'.join(json.dumps(x) for x in o)+'\n'); return
    if fc: # bộ phím FC Mobile: mỗi tổ hợp một lần (thứ tự này khớp với bài h_engine trong ShotsTest)
        LT=lambda ms,on: at(ms,[3,l2[1],l2[2] if on else 0]); RT=lambda ms,on: at(ms,[3,9,255 if on else 0]); r3=318
        def mod(ms,m,k,hold=160): at(ms,[1,m,1]); key(ms+70,k,hold); at(ms+hold+150,[1,m,0])
        def lt(ms,k,hold=160): LT(ms,1); key(ms+70,k,hold); LT(ms+hold+150,0)
        key(6000,down,120); key(6600,left,160); mod(7200,r1,right); mod(8000,l1,right); lt(8800,left); lt(9600,right)
        key(10400,l1,90); lt(11000,down,90); mod(11800,r1,top)
        RT(12600,1); key(13000,r3,80); at(13500,[3,rx[0],rx[1]]); at(13760,[3,rx[0],0]); RT(14400,0)
        o.append({"id":1,"command":"delay","duration":3000}); open(fn+'.json','w').write('\n'.join(json.dumps(x) for x in o)+'\n'); return
    at(5200,[3,0,axes[0][0]+(axes[0][1]-axes[0][0])//2+3])      # cần báo vị trí thật một lần
    key(6000,down,100); key(6800,right,700); key(8000,left,80); key(8500,left,80); key(9200,top,60)
    for i in range(3): key(10200+i*300,l1,80)
    if l2[0]=='abs': at(11400,[3,l2[1],l2[2]]); at(11560,[3,l2[1],axes[l2[1]][0]])
    else: key(11400,l2[1],160)
    at(12200,[3,rx[0],rx[1]]); at(12600,[3,rx[0],rx[2]])
    key(13400,r1,80)
    o.append({"id":1,"command":"delay","duration":2600})
    open(fn+'.json','w').write('\n'.join(json.dumps(x) for x in o)+'\n')
S=(-32768,32767); T=(0,255); H=(-1,1); B=(0,255)
TRIG={"0_teach":(9,10),"0_fc":(9,10),"0_guard":(9,10),"3_ds4_plain":(3,4),"5_xinput_la":(2,5),"1_gamesir":(9,10),"4_xbox":(9,10),"6_switch":()}
std=[304,305,307,308,310,311,312,313,314,315,316,317,318]
pad("1_gamesir","GameSir-Nova 2 Lite",0x3537,0x1010,std,{0:S,1:S,2:S,5:S,9:T,10:T,16:H,17:H},(304,305,307,308),310,311,('abs',10,255),(2,30000,0))
# PlayStation khi máy không có trình điều khiển: □304 ✕305 ○306 △307, L1 308 R1 309, cần phải trục 2/5, cò trục 3/4
pad("3_ds4_plain","Wireless Controller",0x054c,0x09cc,list(range(304,318)),{0:B,1:B,2:B,3:T,4:T,5:B,16:H,17:H},(305,306,304,307),308,309,('abs',3,255),(2,245,128))
pad("4_xbox","Xbox Wireless Controller",0x045e,0x0b13,[304,305,307,308,310,311,314,315,316,317,318],{0:S,1:S,2:S,5:S,9:(0,1023),10:(0,1023),16:H,17:H},(304,305,307,308),310,311,('abs',10,1023),(2,30000,0))
# Tay cầm lạ kiểu XInput, Android không có bảng riêng: cần phải trục 3/4, cò trục 2/5
pad("5_xinput_la","Generic X Gamepad",0x1234,0x5678,[304,305,307,308,310,311,314,315,316,317,318],{0:S,1:S,2:T,3:S,4:S,5:T,16:H,17:H},(304,305,307,308),310,311,('abs',2,255),(3,30000,0),bus="usb")
pad("6_switch","Pro Controller",0x057e,0x2009,[304,305,307,308,309,310,311,312,313,314,315,316,317,318],{0:S,1:S,3:S,4:S,16:H,17:H},(304,305,308,307),310,311,('key',312),(3,30000,0))
pad("0_teach","GameSir-Nova 2 Lite",0x3537,0x1010,std,{0:S,1:S,2:S,5:S,9:T,10:T,16:H,17:H},(304,305,307,308),310,311,('abs',10,255),(2,30000,0),teach=True)
pad("0_guard","GameSir-Nova 2 Lite",0x3537,0x1010,std,{0:S,1:S,2:S,5:S,9:T,10:T,16:H,17:H},(304,305,307,308),310,311,('abs',10,255),(2,30000,0),guard=True)
pad("0_fc","GameSir-Nova 2 Lite",0x3537,0x1010,std,{0:S,1:S,2:S,5:S,9:T,10:T,16:H,17:H},(304,305,307,308),310,311,('abs',10,255),(2,30000,0),fc=True)
