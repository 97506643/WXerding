#!/usr/bin/env python3
"""Read-only scoped ABI checks against extracted Android DEX declarations."""
from pathlib import Path
import argparse, struct

class Scope:
    def __init__(self, path):
        d = self.d = path.read_bytes()
        assert d[:4] == b'dex\n'
        self.u=lambda p:struct.unpack_from('<I', d, p)[0]
        self.h=lambda p:struct.unpack_from('<H', d, p)[0]
        ns,self.so,nt,self.to,np,self.po,self.nf,self.fo,self.nm,self.mo,nc,co=struct.unpack_from('<12I',d,56)
        self.types=[self.string(self.u(self.to+4*i)) for i in range(nt)]
        self.classes={self.types[c]: (self.types[s] if s!=0xffffffff else '',cd) for c,_,s,_,_,_,cd,_ in struct.iter_unpack('<8I',d[co:co+32*nc])}
    def string(self, i):
        p=self.u(self.so+4*i)
        while self.d[p]&128:p+=1
        return self.d[p+1:self.d.index(0,p+1)].decode('utf-8','replace')
    def field(self, i):
        c,t,n=struct.unpack_from('<HHI',self.d,self.fo+8*i)
        return self.types[c],self.string(n),self.types[t]
    def method(self, i):
        c,p,n=struct.unpack_from('<HHI',self.d,self.mo+8*i)
        _,t,off=struct.unpack_from('<III',self.d,self.po+12*p)
        params=''.join(self.types[self.h(off+4+2*k)] for k in range(self.u(off))) if off else ''
        return self.types[c],self.string(n),'('+params+')'+self.types[t]
    def members(self, c):
        _,p=self.classes[c]
        if not p:return
        def read():
            nonlocal p
            v=0; shift=0
            while True:
                b=self.d[p];p+=1;v|=(b&127)<<shift
                if b<128:return v
                shift+=7
        for kind, count in enumerate([read() for _ in range(4)]):
            i=0
            for _ in range(count):
                i+=read(); access=read(); off=read() if kind>1 else 0
                _,n,t=(self.method if kind>1 else self.field)(i)
                yield n,t,off
    def refs(self, off):
        if not off:return
        for p in range(off+16,off+16+self.u(off+12)*2-2,2):
            op=self.d[p]; i=self.h(p+2)
            if 0x52<=op<=0x6d and i<self.nf:yield '.'.join(self.field(i))
            if (0x6e<=op<=0x72 or 0x74<=op<=0x78) and i<self.nm:yield '.'.join(self.method(i))
            if op==0x1a and i<self.u(56):yield 'str='+self.string(i)[:125]
            if op in [0x1f,0x22] and i<len(self.types):yield self.types[i]

def verify(v, folder):
    def pick(a,b): return (a,b)[v]
    mm='com/tencent/mm/'
    chat=mm+'pluginsdk/ui/chat/'
    ui=mm+'ui/'
    fts=mm+'plugin/fts/ui/'
    view='Landroid/view/View;'
    text='Ljava/lang/String;'
    get='getView(I'+view+'Landroid/view/ViewGroup;)'+view
    holder=pick('qw5','p16')
    entry=pick('ak5/h4','wo5/l4')
    input_type=pick('nu5/i','lz5/i')
    specs={}
    def expect(name,*required): specs['L'+name+';']=set(required)
    for cls in (ui+'conversation/t2',ui+'contact/e',ui+'contact/s4',fts+'f0',pick('i22/t2','a52/s1')):
        expect(cls,get)
    expect(pick('i22/c','a52/c'),'a'+text)
    expect(ui+'LauncherUI','getCurrentTabIndex()I','getHomeUI()L'+ui+'HomeUI;')
    expect(ui+'HomeUI','eLandroid/widget/TextView;')
    expect(fts+'FTSBaseMainUI', pick('J5','c6')+'('+text+')Z',pick('m5','t5')+'('+text+')V')
    expect(chat+'ChatFooter','d'+text,'nLandroid/widget/Button;','getToSendEt()L'+input_type+';')
    expect(chat+pick('z1','r2'),'dL'+chat+'ChatFooter;','onClick('+view+')V')
    expect(input_type,'i()'+view,'getText()Landroid/text/Editable;','getInputType()I','setText(Ljava/lang/CharSequence;)V')
    expect('androidx/recyclerview/widget/k3','itemView'+view)
    expect(mm+'view/recyclerview/WxRecyclerAdapter','dataLjava/util/ArrayList;',
           pick('C0','E0')+'(L'+holder+'/s0;I)V',pick('D0','F0')+'(L'+holder+'/s0;ILjava/util/List;)V')
    expect(holder+'/s0','iLjava/lang/Object;')
    expect(holder+'/n0',pick('j0','m0')+'()I')
    expect(pick(mm+'pluginsdk/forward/m','fg5/m'),pick('Sj','lk')+'(L'+entry+';Z)V','dLjava/util/ArrayList;')
    expect(entry,'getItem(I)Landroid/view/MenuItem;')
    expect(pick('ak5/i4','wo5/m4'),'A'+text)
    expect(ui+'transmit/recent/ForwardConversationInfo','d'+text)
    expect(pick(ui+'widget/dialog/l1','tz5/l1'),'gL'+entry+';', 'onBindViewHolder(Landroidx/recyclerview/widget/k3;I)V')
    storage='L'+mm+'storage/'
    contact=storage+pick('z3;','a4;')
    expect(pick('cp5/a0','zt5/a0'),'d'+storage+pick('l4;','m4;'))
    expect(pick('vo5/g','st5/g'),'d'+contact)
    expect(pick('as5/j','ww5/j'),'f'+text)
    expect(pick('gc5/w1','ch5/w1'),'h()V','fLjava/util/List;')
    expect(pick(mm+'chatroom/ui/bd',mm+'chatroom/ui/yd'),'d(Ljava/util/List;)V')
    expect(pick(mm+'chatroom/ui/u3',mm+'chatroom/ui/w3'),get)
    expect(ui+'contact/item/a','B'+contact)
    expect(ui+'contact/item/d','s'+text)
    expect(pick('rr4/d','aw4/d'),'d'+pick('Lvr4/h;','Lew4/h;'))
    expect(pick('vr4/k','ew4/k'),'o()'+text)
    expect(pick('el4/b','lp4/b'),'d'+pick('Lcl4/p;','Ljp4/p;'))
    expect(pick('cl4/p','jp4/p'),'isAd()Z')
    match=pick('l93/y','ed3/y')
    expect(pick('ca3/f','wd3/f'),'r'+contact,'qL'+match+';')
    expect(pick('ca3/p0','wd3/r0'),'qL'+match+';')
    expect(match,'e'+text)
    total=sum(map(len,specs.values()))
    recent=pick('Lak5/w5;','Lwo5/a6;')
    expect(recent[1:-1])
    for path in folder.glob('classes*.dex'):
        dex=Scope(path)
        for c in specs.keys() & dex.classes.keys():
            if c==recent: assert dex.classes[c][0]==pick('Lak5/i4;','Lwo5/m4;')
            missing=specs.pop(c)-{n+t for n,t,_ in dex.members(c)}
            assert not missing,(v,c,missing)
        del dex
    assert not specs, (folder,sorted(specs))
    print(f'8.0.8{v}: {total} list/gesture declarations and recent menu inheritance matched')


def main():
    parser=argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--dex80',type=Path)
    parser.add_argument('--dex81',type=Path)
    args=parser.parse_args()
    versions=[]
    for v, folder in enumerate((args.dex80,args.dex81)):
        base=Path(__file__).resolve().parents[1]/f'overlays/v808{v}/app/src/main/java/com/luckycry/blackearstud/xposed'
        lists=(base/'CloseFriendLists.kt').read_text()
        gestures=(base/'CloseFriendGestures.kt').read_text()
        marker='private val newer = '+('false','true')[v]
        assert marker in lists
        versions.append(lists.replace(marker,''))
        for token in ('installRecent()', 'installRecycler()', 'policy.onRefresh', 'restore(view, row)', 'CloseFriendPosts.isHidden', 'Page.SINGLE', 'Page.STORAGE',
                      'val signature = policy.visibilitySignature()', 'notifyDataSetChanged()', 'val index = chain.args[1] as Int',
                      'MM + "ui.contact.y8" -> Page.RECENT', 'info.javaClass.name != MM + "ui.contact.z8"',
                      'Page.SHARE -> options.share || options.selectors', 'val index = chain.args[1] as Int',
                      'containsCategoryTip(view.getChildAt(i))', 'row.children = hidden', 'row.blockedClick = true',
                      'MM + "ui.conversation.t2" -> Page.CHATS', 'abi("cp5.a0", "zt5.a0") -> Page.CHATS',
                      'abi("vo5.g", "st5.g") -> Page.ADDRESS', 'headerChild(view)', 'containsImageView(view.getChildAt(it))',
                      'installGroupMembers()', 'installGroupList()', 'abi("gc5.w1", "ch5.w1")',
                      'abi(MM + "chatroom.ui.bd", MM + "chatroom.ui.yd")', 'filterMembers(original)',
                      'setField(adapter, "f", original)', 'Page.GROUP -> true',
                      'abi(MM + "chatroom.ui.u3", MM + "chatroom.ui.w3")'):
            assert token in lists, token
        for forbidden in ('headers.invoke(owner)', '!intent.hasExtra("INTENT_KEY_SELECT_CONTACT_FROM_SCENE_SUB_TYPE")'):
            assert forbidden not in lists, forbidden
        for token in ('PasswordTransformationMethod','editorAllowed','if (handled) null else chain.proceed()',
                      'native.dispatchTouchEvent(event)', 'policy.showHistory', 'policy.quickReveal', 'target.overlay.add(curtain)',
                      'old.overlay.remove(curtain)', 'policy.historyHidden(id)', 'target.text.clear()', 'account == other.account'):
            assert token in gestures, token
        if folder: verify(v,folder)
    assert versions[0]==versions[1]
    print('PASS scoped list and foreground gesture source contracts')


if __name__=='__main__':main()
