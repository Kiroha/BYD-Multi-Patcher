#!/usr/bin/env python3
"""Check the exact supplied Waze APK and four unsigned production-patched fixtures.

Usage: python3 tests/waze/check_5255.py base.stock.apk <directory-with-base.patched.0..3.apk>
No application execution. The frozen patchmap was derived from the supplied original.
"""
import struct, pathlib
class Dex:
 def __init__(self,path):
  self.path=path;self.b=pathlib.Path(path).read_bytes();self.strings=[self.str(self.u32(self.u32(0x3c)+4*i)) for i in range(self.u32(0x38))];self.types=[self.strings[self.u32(self.u32(0x44)+4*i)] for i in range(self.u32(0x40))];self.methods=[];self.fields=[];self.codes=[];self.protos=[]
  for i in range(self.u32(0x48)):
   p=self.u32(0x4c)+12*i;params=self.u32(p+8)
   args=[self.types[self.u16(params+4+2*j)] for j in range(self.u32(params))] if params else []
   self.protos.append("("+"".join(args)+")"+self.types[self.u32(p+4)])
  for i in range(self.u32(0x50)):
   p=self.u32(0x54)+8*i;self.fields.append((self.types[self.u16(p)],self.strings[self.u32(p+4)],self.types[self.u16(p+2)]))
  for i in range(self.u32(0x58)):
   p=self.u32(0x5c)+8*i;self.methods.append((self.types[self.u16(p)],self.strings[self.u32(p+4)],self.u16(p+2)))
  for i in range(self.u32(0x60)):
   p=self.u32(0x64)+32*i;o=self.u32(p+24)
   if not o:continue
   sf,o=self.uleb(o);ins,o=self.uleb(o);dm,o=self.uleb(o);vm,o=self.uleb(o)
   for _ in range(sf+ins):_,o=self.uleb(o);_,o=self.uleb(o)
   for n in (dm,vm):
    idx=0
    for _ in range(n):
     v,o=self.uleb(o);idx+=v;acc,o=self.uleb(o);co,o=self.uleb(o)
     if co:self.codes.append((co+16,co+16+2*self.u32(co+12),idx))
  self.codes.sort()
 def u16(self,p):return struct.unpack_from('<H',self.b,p)[0]
 def u32(self,p):return struct.unpack_from('<I',self.b,p)[0]
 def uleb(self,p):
  v=0;s=0
  while 1:
   x=self.b[p];p+=1;v|=(x&127)<<s;s+=7
   if x<128:return v,p
 def str(self,p):
  _,p=self.uleb(p);return self.b[p:self.b.index(0,p)].decode('utf-8','replace')
 def owner(self,p):return next((x for x in self.codes if x[0]<=p<x[1]),None)
 def info(self,p):
  x=self.owner(p);return (*x,self.methods[x[2]]) if x else None
 def refs(self,start,end):
  for p,n in self.insns(start,end):
   op=self.b[p];idx=self.u16(p+2) if n>=4 else 0
   if op==0x1a:yield p,'string',idx,self.strings[idx]
   elif op in (0x1c,0x1f,0x20,0x22,0x23):yield p,'type',idx,self.types[idx]
   elif 0x52<=op<=0x6d:yield p,'field',idx,self.fields[idx]
   elif 0x6e<=op<=0x78:yield p,'method',idx,self.methods[idx]
 def insns(self,s,e):
  p=s
  while p<e:
   n=width(self.b,p);yield p,n;p+=n
  if p!=e:raise Exception(('badend',hex(p),hex(e)))
 def dump(self,s,e):
  refs={p:(k,i,r) for p,k,i,r in self.refs(s,e)}
  for p,n in self.insns(s,e):print(hex(p),self.b[p:p+n].hex(),refs.get(p,''))
def width(b,p):
 op=b[p]
 if op==0:
  k=b[p+1]
  if k==1:return 8+4*struct.unpack_from('<H',b,p+2)[0]
  if k==2:return 4+8*struct.unpack_from('<H',b,p+2)[0]
  if k==3:return 8+((struct.unpack_from('<H',b,p+2)[0]*struct.unpack_from('<I',b,p+4)[0]+1)//2)*2
  return 2
 if op in (0x18,):return 10
 if op in (0x03,0x06,0x09,0x14,0x17,0x1b,0x24,0x25,0x26,0x2a,0x2b,0x2c) or 0x6e<=op<=0x72 or 0x74<=op<=0x78 or op in (0xfc,0xfd):return 6
 if op in (0xfa,0xfb):return 8
 if op in (0x02,0x05,0x08,0x13,0x15,0x16,0x19,0x1a,0x1c,0x1f,0x20,0x22,0x23,0x29,0xfe,0xff) or 0x2d<=op<=0x3d or 0x44<=op<=0x6d or 0x90<=op<=0xaf or 0xd0<=op<=0xe2:return 4
 return 2


def branch_targets(dex, start, end):
 for p,n in dex.insns(start,end):
  op=dex.b[p]
  if op==0x28: yield p,p+struct.unpack_from('<b',dex.b,p+1)[0]*2
  elif op==0x29 or 0x32<=op<=0x3d: yield p,p+struct.unpack_from('<h',dex.b,p+2)[0]*2
  elif op==0x2a: yield p,p+struct.unpack_from('<i',dex.b,p+2)[0]*2
  elif op in (0x2b,0x2c):
   payload=p+struct.unpack_from('<i',dex.b,p+2)[0]*2
   assert start<=payload<end, ('switch payload',hex(p),hex(payload))
   count=dex.u16(payload+2)
   targets=payload+8 if op==0x2b else payload+4+4*count
   for i in range(count): yield p,p+struct.unpack_from('<i',dex.b,targets+4*i)[0]*2

def verify_vehicle_pill_padding(dex):
 # The source has adjacent overloads padding(Modifier,PaddingValues) and
 # padding-3ABfNKs(Modifier,float). A valid method-id alone cannot distinguish
 # them: ART rejects the former when passed the 20dp constant in v1.
 site=0x3b9bd4;call=site+6
 owner=dex.owner(site)
 assert owner and dex.methods[owner[2]][:2]==('Lcom/waze/main_screen/ac/a/a;','a'), 'VehicleTypePill owner'
 assert dex.b[site:call]==bytes.fromhex('1501a0410000'), 'VehicleTypePill must load float 20dp into v1'
 assert dex.b[call]==0x71 and dex.b[call+1]==0x20, 'VehicleTypePill must invoke a static two-word function'
 assert dex.u16(call+4)==0x001a, 'VehicleTypePill arguments must be modifier v10 and scalar v1'
 cls,name,proto=dex.methods[dex.u16(call+2)]
 descriptor=dex.protos[proto]
 assert (cls,name,descriptor)==(
  'Landroidx/compose/foundation/layout/PaddingKt;', 'padding-3ABfNKs',
  '(Landroidx/compose/ui/Modifier;F)Landroidx/compose/ui/Modifier;'), (
   'VehicleTypePill 20dp scalar call requires float overload; ART rejects PaddingValues object overload',
   cls,name,descriptor)
 assert dex.b[call+6:call+8]==bytes.fromhex('0c03'), 'VehicleTypePill must retain modifier result in v3'


def reject_historical_padding_bug(dex):
 # Reintroduce the previously shipped wrong overload from its semantic
 # descriptor, without trusting either production's table or a numeric id.
 wrong=[i for i,(cls,name,proto) in enumerate(dex.methods)
  if (cls,name,dex.protos[proto])==('Landroidx/compose/foundation/layout/PaddingKt;', 'padding',
   '(Landroidx/compose/ui/Modifier;Landroidx/compose/foundation/layout/PaddingValues;)Landroidx/compose/ui/Modifier;')]
 assert len(wrong)==1, 'historical wrong padding overload must be present exactly once'
 previous=dex.b
 changed=bytearray(previous);struct.pack_into('<H',changed,0x3b9bd4+8,wrong[0]);dex.b=bytes(changed)
 try:
  verify_vehicle_pill_padding(dex)
 except AssertionError as error:
  assert 'float overload' in str(error), ('negative padding check failed for an unrelated reason',error)
 else:
  raise AssertionError('historical ART-incompatible padding invocation was accepted')
 finally:
  dex.b=previous


def verify_header(data):
 import hashlib,zlib
 assert data[:4]==b'dex\n'
 assert struct.unpack_from('<I',data,32)[0]==len(data)
 assert data[12:32]==hashlib.sha1(data[32:]).digest(), 'DEX SHA-1'
 assert struct.unpack_from('<I',data,8)[0]==zlib.adler32(data[12:])&0xffffffff, 'DEX Adler-32'

def main():
 import hashlib,json,tempfile,zipfile,sys
 spec=json.loads(pathlib.Path(__file__).with_name('5255-patchmap.json').read_text())
 gps=json.loads(pathlib.Path(__file__).with_name('native-location-patchmap.json').read_text())
 source=pathlib.Path(sys.argv[1]);directory=pathlib.Path(sys.argv[2]);assert hashlib.sha256(source.read_bytes()).hexdigest()==spec['base_sha256']
 with zipfile.ZipFile(source) as original, tempfile.TemporaryDirectory(prefix='waze-dex-check-') as temporary:
  for mask in range(4):
   methods_checked=0;branches_checked=0
   with zipfile.ZipFile(directory/f'base.patched.{mask}.apk') as patched:
    assert patched.namelist()==original.namelist(), 'APK entries changed'
    assert patched.testzip() is None, 'APK CRC'
    for name in original.namelist():
     before=original.read(name);after=patched.read(name)
     if name not in ('classes5.dex','classes6.dex','classes7.dex'):
      assert after==before, ('unrelated APK entry changed',name)
      continue
     verify_header(before);verify_header(after)
     edits=[r for r in spec['layout'] if r['dex']==name]
     edits += [r for r in gps['edits'] if r['dex']==name]
     if name=='classes6.dex':
      if mask&1:edits+=spec['ev']
      if mask&2:edits+=spec['mic']['patches']
     expected=bytearray(before);allowed=[]
     for edit in sorted(edits,key=lambda x:x['offset']):
      p=edit['offset'];b=bytes.fromhex(edit['before']);a=bytes.fromhex(edit['after']);assert len(a)==len(b)
      assert before[p:p+len(b)]==b, ('wrong frozen preimage',name,hex(p))
      assert after[p:p+len(a)]==a, ('wrong production replacement',name,hex(p))
      assert all(p+n<=q or q+k<=p for q,k in allowed for n in [len(b)]), 'overlapping edits'
      allowed.append((p,len(b)));expected[p:p+len(a)]=a
     expected[8:32]=after[8:32]
     assert after==expected, ('bytes outside approved edits changed',name,mask)
     # Real method ownership, complete instruction decoding, call result adjacency,
     # and all branch destinations are independent of production patch application.
     path=pathlib.Path(temporary)/name;path.write_bytes(before);stock=Dex(path)
     path.write_bytes(after);dex=Dex(path)
     assert dex.codes==stock.codes, 'DEX method boundaries changed'
     if name=='classes6.dex':
      verify_vehicle_pill_padding(dex)
      reject_historical_padding_bug(dex)
      from native_location_check import verify_native_location, reject_native_location_regressions
      verify_native_location(stock,dex)
      reject_native_location_regressions(stock,dex)
     owners=set()
     for edit in edits:
      if edit.get('kind')=='try_item':
       assert name=='classes6.dex' and edit['offset']==0x3515a0 and edit['code']==0x35144c, 'unexpected exception table edit'
       continue # verify_native_location checks table ownership, ranges and original catch-all target.
      p=edit['offset'];owner=dex.owner(p);assert owner, ('not executable code',name,hex(p))
      assert p+len(bytes.fromhex(edit['after']))<=owner[1], 'cross-code-item edit'
      if 'owner' in edit:
       assert list(dex.methods[owner[2]])==edit['owner'], 'unexpected method owner'
      owners.add(owner)
     for start,end,method in owners:
      instructions=list(dex.insns(start,end));starts={p for p,n in instructions}
      executable={p for p,n in instructions if dex.b[p]!=0 or dex.b[p+1]==0}
      previous=None
      for p,n in instructions:
       op=dex.b[p]
       if op in (0x0a,0x0b,0x0c):
        assert previous is not None and (0x6e<=dex.b[previous]<=0x78 or dex.b[previous] in (0x24,0x25,0xfc,0xfd,0xfa,0xfb)), ('orphan move-result',name,hex(p))
       previous=p
      for at,target in branch_targets(dex,start,end):
       assert target in executable, ('invalid branch target',name,hex(at),hex(target))
       branches_checked+=1
      for at,kind,index,value in dex.refs(start,end):
       assert value is not None, ('unresolved constant-pool operand',hex(at))
      methods_checked+=1
     # Frozen identities ensure string data/table, manifest and every unrelated body
     # are preserved even with the runtime-built CCS_TYPE2 default enabled.
   print(f'Waze 5.25.5.0 native mask={mask} PASS: {len(spec["layout"])} layout edits, {methods_checked} methods, {branches_checked} branch targets; native GPS settings 8 permission/provider states and 4 negative regressions; float-padding contract; APK/DEX integrity and unmodified bytes preserved')
if __name__=='__main__':main()
