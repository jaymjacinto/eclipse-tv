"""Build an offline channel-name index. This stores links, never copies the logos.
Run from repo root with Python 3. Optional first argument is a folder with cached
tree.json, channels.raw and logos.raw as obtained from the three URLs below.
"""
import collections, json, pathlib, re, struct, sys, urllib.request, urllib.parse
from pathlib import Path

ROOT=Path(__file__).resolve().parents[1]
def load(name,url):
    data=(Path(sys.argv[1])/name).read_bytes() if len(sys.argv)>1 else urllib.request.urlopen(url,timeout=90).read()
    return json.loads(data)
tree=load('tree.json','https://api.github.com/repos/tv-logo/tv-logos/git/trees/main?recursive=1')
assert not tree['truncated']
channels=load('channels.raw','https://iptv-org.github.io/api/channels.json')
logos=load('logos.raw','https://iptv-org.github.io/api/logos.json')
records=collections.defaultdict(dict)
def add(cc,label,url,rank):
    label=''.join(ch for ch in label.lower().replace('&','and') if ch.isalnum() or ch=='+')
    if not label or len(label)>90 or not url or any(c in url for c in '\t\r\n'):return
    k=label+'.'+cc.lower().replace('uk','gb')
    records[k][url]=max(rank,records[k].get(url,0))
for item in tree['tree']:
    path=item['path']
    if not path.startswith('countries/') or not path.endswith('.png') or item.get('size',0)>500000:continue
    stem,_,cc=Path(path).stem.rpartition('-')
    if not re.fullmatch('[a-z]{2}',cc):continue
    url='@'+urllib.parse.quote(path.removeprefix('countries/'))
    name=re.sub('(-(?:color|white|black|logo|hz|hd|icon|light|dark))+$','',stem)
    score=105 if name==stem else 90
    add(cc,name,url,score)
    if '-plus' in name:add(cc,name.replace('-plus','+'),url,score)
    if '/us-local/' in path:
        call=re.search(r'\b([kw][a-z]{2,3})$',name)
        if call:add(cc,call[1],url,110)
    if cc=='us':
        for alias in {'usa':['usa network'],'oxygen-true-crime':['oxygen'],'pursuit':['pursuit channel'],'tv-land':['tvland'],'a-and-e':['a&e'],'discovery-channel':['discovery']}.get(name,[]):
            add(cc,alias,url,120)
byid={row['id']:row for row in channels if not row['closed'] and not row['is_nsfw']}
safe={'i.imgur.com','upload.wikimedia.org','images.pluto.tv','jiotvimages.cdn.jio.com','static.wikia.nocookie.net','i.ibb.co','dtil.tmsimg.com','thumb.wikimedia.org','image.roku.com','raw.githubusercontent.com','ltsk-cdn.s3.eu-west-1.amazonaws.com'}
for l in logos:
    c=byid.get(l['channel'])
    if not c or not l['in_use'] or l['feed'] or l['format'] not in ('PNG','JPEG','SVG','WEBP'):continue
    url=l['url']
    if not url.startswith('https://') or len(url)>360 or urllib.parse.urlparse(url).hostname not in safe:continue
    cc=c['country']
    if not cc:continue
    score=60 if 'white' in l['tags'] else 45
    for name in [c['id'].split('.')[0],c['name']]+c['alt_names'][:3]:
        add(cc,name,url,score)
# Numbered feeds may use an abbreviated service name.
if any(item['path']=='misc/media/flosports.png' for item in tree['tree']):
    add('us','flsp','https://raw.githubusercontent.com/tv-logo/tv-logos/main/misc/media/flosports.png',108)
for alias,target in {
    'turnerclassicmovies':'tcm','discovery':'discoverychannel','ion':'iontelevision',
    'bouncetv':'bounce','byu':'byutv','bloomberg':'bloombergtelevision',
    'hallmark':'hallmarkchannel','heroesandiconstv':'heroesandicons','lifetimenetwork':'lifetime',
    'smithsoniannetwork':'smithsonianchannel','starzkids':'starzkidsandfamily',
    'reelzchannel':'reelz','peacock':'nbcpeacockflat','btn+':'btn'
}.items():
    if target+'.us' in records:records.setdefault(alias+'.us',records[target+'.us'])
# Unqualified names resolve only if unique across countries or a known US brand.
countries=collections.defaultdict(list)
for key in records:countries[key.rsplit('.',1)[0]].append(key)
for name,keys in countries.items():
    if len(keys)==1:records[name+'.']=records[keys[0]]
    elif name in ('oxygen','oxygentruecrime','usanetwork','pursuit','trutv','tvland') and name+'.us' in records:
        records[name+'.']=records[name+'.us']
# Sorted keys reference a de-duplicated pool. Mobile devices read the bytes
# once, then binary-search them without creating tens of thousands of objects.
pool=bytearray()
index={}
def put(data):
    if data not in index:
        index[data]=len(pool)
        pool.extend(data+b'\0')
    return index[data]
items=[]
for key in sorted(records):
    links=records[key]
    best=sorted(links,key=lambda x:(-links[x],x))
    other=next((x for x in best[1:] if x.startswith('@')!=best[0].startswith('@')),None)
    link='\t'.join([best[0]]+([other] if other else best[1:2]))
    items.append(struct.pack('>ii',put(key.encode()),put(link.encode())))
dest=ROOT/'app/src/main/assets/live-station-index.bin'
dest.parent.mkdir(parents=True,exist_ok=True)
dest.write_bytes(struct.pack('>i',len(items))+b''.join(items)+pool)
print(len(items),'keys,',len(countries),'names,',dest.stat().st_size,'bytes')
