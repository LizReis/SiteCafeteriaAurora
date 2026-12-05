// Testa o JS real com DOM mínimo: sem navegador ou dependências adicionais.
const test=require('node:test');
const assert=require('node:assert/strict');
const fs=require('node:fs');
const vm=require('node:vm');
const path=require('node:path');
const script=fs.readFileSync(path.join(__dirname,'../src/main/resources/static/js/scripts.js'),'utf8');
function element(index) {
  const classes=new Set(),attrs=new Map(),events=new Map();
  return {
    dataset:{reviewIndex:String(index)},classList:{
      add:(...v)=>v.forEach(x=>classes.add(x)),remove:(...v)=>v.forEach(x=>classes.delete(x)),
      contains:v=>classes.has(v),toggle:(v,on)=>on?classes.add(v):classes.delete(v)
    },setAttribute:(k,v)=>attrs.set(k,v),removeAttribute:k=>attrs.delete(k),
    getAttribute:k=>attrs.get(k),addEventListener:(k,cb)=>events.set(k,cb),
    click:()=>events.get('click')?.()
  };
}
function setup(n,demo=true) {
  const cards=Array.from({length:n},(_,i)=>element(i)),dots=n>1?cards.map((_,i)=>element(i)):[];
  const prev=element(-1),next=element(-1);
  const track=n?{children:cards,dataset:{demo:String(demo)},querySelectorAll:()=>cards,
    get firstElementChild(){return cards[0]},get lastElementChild(){return cards.at(-1)},
    prepend(c){cards.splice(cards.indexOf(c),1);cards.unshift(c)},
    append(c){cards.splice(cards.indexOf(c),1);cards.push(c)}
  }:null;
  const document={addEventListener:(event,cb)=>cb(),
    querySelector:s=>({'.carousel-track':track,'.next-btn':next,'.prev-btn':prev})[s],
    querySelectorAll:s=>s==='.carousel-dots .dot'?dots:[]};
  vm.runInNewContext(script,{document,window:{}});
  return {cards,dots,prev,next,active:()=>cards.find(c=>c.classList.contains('center-card'))};
}
test('demo navega por todas as avaliações de zero a dez sem comprimir o carrossel',()=>{
  for(let n=0;n<=10;n++){
    const {cards,dots,prev,next,active}=setup(n);
    assert.equal(cards.length,n);
    if(!n){assert.equal(active(),undefined);continue}
    assert.equal(active().dataset.reviewIndex,'0');
    const check=()=>{
      assert.equal(cards.filter(c=>c.classList.contains('center-card')).length,1);
      assert.ok(cards.filter(c=>!c.classList.contains('outside-window')).length<=5);
      if(n>1)assert.equal(dots.filter(d=>d.getAttribute('aria-current')==='true').length,1);
    };
    check();
    if(n>1){
      for(let i=1;i<=n;i++){next.click();assert.equal(active().dataset.reviewIndex,String(i%n));check()}
      prev.click();assert.equal(active().dataset.reviewIndex,String(n-1));check();
      for(let i=0;i<n;i++){dots[i].click();assert.equal(active().dataset.reviewIndex,String(i));check()}
    }
  }
});
test('perfil local mantém posição inicial anterior',()=>{
  const {active}=setup(5,false);
  assert.equal(active().dataset.reviewIndex,'2');
});
