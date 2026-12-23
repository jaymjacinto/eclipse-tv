// Run from the Eclipse root with Node and Inkscape. All coordinates share one viewBox.
// Static Android launcher aliases use their own swatches. Compose tints a cached alpha layer.
import {writeFileSync} from 'node:fs';
import {execFileSync} from 'node:child_process';
const root='app/src/main/res/';
const rim='M44 236 C46 187 88 141 141 141 C195 141 228 181 228 231 C228 275 203 308 162 323 C196 309 218 277 218 238 C218 191 180 154 133 154 C87 154 48 189 44 236 Z';
const star='M190 161 Q197 167 212 144 Q202 162 206 165 Q211 168 235 169 Q209 169 206 173 Q203 178 209 194 Q201 177 197 175 Q192 172 177 188 Q189 173 188 170 Q183 167 164 166 Q186 166 190 161 Z';
const e=(x,w)=>[193,221,249].map(y=>'M'+x+' '+(y+11)+' q0 -11 9 -11 h'+(w-11)+' q2 0 2 2 v3 q0 8 -8 8 h-'+(w-8)+' Z').join(' ');
const letters=[
 e(254,68),
 'M397 193 V202 Q397 206 393 206 H355 Q348 206 348 214 V241 Q348 249 355 249 H394 Q397 249 397 252 V259 Q397 262 394 262 H355 Q334 262 334 242 V213 Q334 193 355 193Z',
 'M410 196 Q410 193 413 193 H421 Q424 193 424 196 V241 Q424 249 432 249 H466 Q469 249 469 252 V259 Q469 262 466 262 H431 Q410 262 410 242Z',
 'M480 196 Q480 193 483 193 H491 Q494 193 494 196 V259 Q494 262 491 262 H483 Q480 262 480 259Z',
 'M508 196 Q508 193 511 193 H555 Q574 193 574 212 V220 Q574 239 555 239 H522 V259 Q522 262 519 262 H511 Q508 262 508 259Z M522 206 V226 H553 Q560 226 560 219 V213 Q560 206 553 206Z',
 'M654 193 V198 Q654 206 646 206 H604 Q597 206 597 213 Q597 221 604 221 H636 Q655 221 655 241 Q655 262 635 262 H585 V257 Q585 249 593 249 H634 Q642 249 642 241 Q642 234 634 234 H603 Q584 234 584 214 Q584 193 604 193Z',
 e(666,66)
].join(' ');
const circle='M44 235 A92 94 0 1 0 228 235 A92 94 0 1 0 44 235Z';
const defs='<defs>'+[2,5,9,15].map(r=>'<filter id="g'+r+'" x="-65%" y="-65%" width="230%" height="230%"><feGaussianBlur stdDeviation="'+r+'"/></filter>').join('')+'</defs>';
const path=(d,color,opacity=1,blur=0)=>'<path fill-rule="evenodd" d="'+d+'" fill="'+color+'" opacity="'+opacity+'" '+(blur?'filter="url(#g'+blur+')"':'')+'/>';
const light=(color)=>path(rim,color,.66,15)+path(rim,color,.50,5)+path(rim,color)+path(star,color,.95,9)+path(star,color,.85,2);
const white=path(rim,'white',.32)+path(star,'white',.85,5)+path(star,'white')+'<circle cx="198" cy="168" r="7" fill="white"/>';
const text=path(letters,'#fcfcfc');
const full=(c)=>path(circle,'#0b0c0f',.95)+light(c)+white+text;
function svg(content,box='15 113 726 232'){
 return '<svg xmlns="http://www.w3.org/2000/svg" viewBox="'+box+'">'+defs+content+'</svg>';
}
function render(content,name,width,box){
 execFileSync('inkscape',['--pipe','--export-type=png','--export-filename='+root+'drawable-nodpi/'+name+'.png','--export-width='+width],{input:svg(content,box)});
}
render(light('white'),'totality_light',640,'8 107 256 256');
render(white,'totality_flare',640,'8 107 256 256');
render(full('#85ffce'),'app_logo_wordmark',968);
writeFileSync('branding/Totality.svg',svg(full('#85ffce')));
function vector(name,w,h,inner){
 writeFileSync(root+'drawable/'+name+'.xml','<vector xmlns:android="http://schemas.android.com/apk/res/android" android:width="'+w+'dp" android:height="'+h+'dp" android:viewportWidth="'+w+'" android:viewportHeight="'+h+'">\n'+inner+'\n</vector>\n');
}
function layer(d,color,alpha=1){
 return '<path android:pathData="'+d+'" android:fillColor="'+color+'" android:fillAlpha="'+alpha+'"/>\n';
}
function group(x,y,s,paths){return '<group android:translateX="'+x+'" android:translateY="'+y+'" android:scaleX="'+s+'" android:scaleY="'+s+'">\n'+paths+'</group>'}
function symbol(c){
 return layer(circle,'#0A0B0E')+[32,20,10,4].map(w=>'<path android:pathData="'+rim+'" android:strokeColor="'+c+'" android:strokeAlpha="0.055" android:strokeWidth="'+w+'" android:strokeLineJoin="round"/>').join('\n')+layer(rim,c)+layer(rim,'#FFFFFF',.25)+layer(star,'#FFFFFF')+layer('M191 168 A7 7 0 1 0 205 168 A7 7 0 1 0 191 168Z','#FFFFFF');
}
for (const [variant,c] of Object.entries({'':'#85FFCE',_arctic_blue:'#77CCFF',_emerald:'#37E191',_rose_gold:'#FFAAB9',_copper:'#FFA465',_graphite:'#C8CBCE'})){
 vector('eclipse_icon'+variant,108,108,layer('M0 0H108V108H0Z','#151519')+group(-5.84,-49.4,.44,symbol(c)));
 vector('eclipse_banner'+variant,320,180,layer('M0 0H320V180H0Z','#111114')+group(4,-2,.40,symbol(c)+layer(letters,'#FCFCFC')));
}
for(const [variant,c] of Object.entries({'':'#85FFCE',_ice:'#77CCFF',_purple:'#C397FF',_gold:'#FFCE74',_red:'#FF6868'})){
 vector('eclipse_wordmark'+variant,726,232,group(-15,-113,1,symbol(c)+layer(letters,'#FCFCFC')));
}
vector('totality_letters',704,200,group(-33,-135,1,layer(letters,'#FCFCFC')));
