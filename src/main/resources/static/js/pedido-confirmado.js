/* Acompanhamento de pedidos registrados no ambiente atual. */
(() => {
  'use strict';
  const root = document.querySelector('.order-confirmed');
  if (!root) return;
  const demo=root.dataset.demo==='true';
  const STATUS = Object.freeze({
    RECEBIDO: {step:0,title:'Pedido recebido',description:'Recebemos o seu pedido e vamos começar o preparo.'},
    EM_PREPARO: {step:1,title:'Em preparo',description:'Nossa equipe já está preparando o seu pedido.'},
    PRONTO: {step:1,title:'Pronto, aguardando saída para entrega',description:'Seu pedido está pronto e aguarda a saída do entregador.'},
    EM_ENTREGA: {step:2,title:'Em entrega',description:'Seu pedido saiu para entrega e está a caminho!'},
    CONCLUIDO: {step:3,title:'Pedido entregue',description:'Seu pedido foi entregue! Obrigado por escolher o Café Aurora.'},
    CANCELADO: {step:-1,title:'Pedido cancelado',description:'Este pedido foi cancelado.'}
  });
  const ICONS = Object.freeze({
    RECEBIDO:'<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2.5"><path d="m5 12 5 5L20 7"/></svg>',
    EM_PREPARO:'<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.35"><path d="M6 17v-4a5 5 0 0 1-1-9 5 5 0 0 1 6 1 5 5 0 0 1 6-1 5 5 0 0 1 1 9v4"/><path d="M6 16h12v4H6z"/></svg>',
    EM_ENTREGA:'<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.4"><circle cx="5" cy="17" r="3"/><circle cx="19" cy="17" r="3"/><path d="m5 17 5-8 4 8h5l-3.5-8H12M9 7h3M13 4h3l1.5 3H21"/></svg>',
    CONCLUIDO:'<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="1.5"><path d="m2.5 11.5 9.5-8 9.5 8V21h-7v-7H9v7H2.5Z"/></svg>',
    CANCELADO:'<svg viewBox="0 0 24 24" aria-hidden="true" fill="none" stroke="currentColor" stroke-width="2"><path d="M5 5l14 14M19 5L5 19"/></svg>'
  });
  const byId=id=>document.getElementById(id);
  const money=cents=>(cents/100).toLocaleString('pt-BR',{style:'currency',currency:'BRL'});
  const cap=(text,length)=>String(text||'').slice(0,length);
  let order=null;
  const layout=root.querySelector('.confirmed-layout');
  const button=byId('toggle-confirmed-details'),summary=byId('confirmed-summary');
  const review=byId('review-order-button');
  button.disabled=true;
  const cup=root.querySelector('.confirmed-cup');
  cup?.addEventListener('error',()=>{
    // Foto temporária se a arte fornecida ainda não tiver sido enviada a static/img.
    if(!cup.src.endsWith('/img/cupPrincipal.jpg'))cup.src='/img/cupPrincipal.jpg';
  });

  function renderSummary() {
    const container=byId('confirmed-summary-items');container.replaceChildren();
    for(const item of order.itens) {
      const row=document.createElement('article');row.className='confirmed-summary-item';
      const img=document.createElement('img');img.src=item.imagemUrl || '/img/produto-sem-imagem.svg';img.alt=item.nomeProduto;
      img.onerror=()=>{img.onerror=null;img.src='/img/produto-sem-imagem.svg';};
      const info=document.createElement('div'),name=document.createElement('h3'),units=document.createElement('p');
      name.textContent=item.nomeProduto;
      units.textContent=item.quantidade+' unidade(s) × '+money(Math.round(item.precoUnitario*100))+' = '+money(Math.round(item.subtotal*100));
      info.append(name,units);row.append(img,info);container.append(row);
    }
    byId('confirmed-item-count').textContent=order.itens.reduce((n,p)=>n+p.quantidade,0)+' itens no seu pedido';
    byId('confirmed-subtotal').textContent=money(Math.round(order.subtotal*100));
    byId('confirmed-delivery').textContent=money(Math.round(order.taxaEntrega*100));
    byId('confirmed-total').textContent=money(Math.round(order.total*100));
    const pickup=order.tipoAtendimento==='RETIRADA';
    byId('confirmed-address-heading').textContent=pickup?'Retirada no local':'Endereço de entrega';
    byId('confirmed-address').textContent=pickup?'Retirada no local — aguarde o pedido ficar pronto.':order.enderecoEntrega;
    byId('order-reference').textContent='Pedido #'+order.id+' registrado · '+new Date(order.criadoEm).toLocaleString('pt-BR');
  }
  function applyStatus(next) {
    const status=STATUS[next];if(!status)return;
    order.status=next;
    const pickup=order.tipoAtendimento==='RETIRADA';
    const step=pickup&&next==='PRONTO'?2:status.step;
    byId('current-status-label').textContent=pickup&&next==='CONCLUIDO'?'Retirada concluída':pickup&&next==='PRONTO'?'Pronto para retirada':status.title;
    byId('current-status-description').textContent=pickup&&next==='CONCLUIDO'
      ?'Retirada concluída. Obrigado por escolher o Café Aurora!'
      :pickup&&next==='PRONTO'?'Seu pedido está pronto para retirada.':status.description;
    byId('current-status-icon').innerHTML=ICONS[next==='PRONTO'?'RECEBIDO':next];
    const steps=root.querySelectorAll('.tracking-step');
    if(steps[2]) {
      steps[2].querySelector('svg').outerHTML=pickup?ICONS.RECEBIDO:ICONS.EM_ENTREGA;
      steps[2].querySelector('.sr-only').textContent=pickup?'Pronto para retirada':'Em entrega';
    }
    if(steps[3])steps[3].querySelector('.sr-only').textContent=pickup?'Retirado':'Entregue';
    // As 3 conexões ocupam exatamente um terço da linha cada.
    // Entrega: PRONTO permanece no preparo; retirada: PRONTO ocupa a posição 2.
    root.querySelector('.tracking-steps').style.setProperty(
      '--tracking-progress',String(Math.max(0,step)/3)
    );
    root.querySelectorAll('.tracking-step').forEach(el=>{
      const n=Number(el.dataset.step);
      el.classList.toggle('is-done',step>=0&&n<step);
      el.classList.toggle('is-current',n===step);
      if(n===step)el.setAttribute('aria-current','step');
      else el.removeAttribute('aria-current');
    });
    review.disabled=next!=='CONCLUIDO'||order.jaAvaliado;
    byId('review-feedback').hidden=!order.jaAvaliado;
    byId('review-feedback').textContent=order.jaAvaliado?'A avaliação deste pedido já foi registrada.':'';
    document.dispatchEvent(new CustomEvent('cafeaurora:review-status',{detail:{status:next,jaAvaliado:order.jaAvaliado}}));

  }
  button.addEventListener('click',()=>{
    document.dispatchEvent(new CustomEvent('cafeaurora:toggle-details'));
  });

  review.addEventListener('click',()=>{
    if (review.disabled) return;
    document.dispatchEvent(new CustomEvent('cafeaurora:open-review'));
  });
  const warning=document.createElement('p');
  warning.id='tracking-update-warning';warning.setAttribute('role','status');warning.hidden=true;
  byId('current-status-description').after(warning);
  const token=new URLSearchParams(location.hash.slice(1)).get('pedido');
  const valid=token&&/^[A-Za-z0-9_-]{43}$/.test(token);
  let timer=null,inflight=null,controller=null,disposed=false,permanent=false,failures=0;
  const terminal=()=>order&&['CONCLUIDO','CANCELADO'].includes(order.status);
  function clearTimer(){clearTimeout(timer);timer=null;}
  function schedule(){
    clearTimer();
    if(!disposed&&!permanent&&!terminal()&&document.visibilityState==='visible')
      timer=setTimeout(load,Math.min(15000*2**Math.min(failures,2),60000));
  }
  const retry=byId('retry-pix');
  let retrying=false;
  function setText(id,text) {
    const element=byId(id);
    if(element.textContent!==text)element.textContent=text;
  }
  function renderPayment(data) {
    const labels={PIX:'Pix',DINHEIRO:'Dinheiro',CARTAO_CREDITO:'Cartão de crédito',CARTAO_DEBITO:'Cartão de débito'};
    const amount=data.trocoPara==null?'':' · Troco de '+money(Math.round(data.troco*100))+' para '+money(Math.round(data.trocoPara*100));
    const place=data.formaPagamento==='PIX'?'':(data.tipoAtendimento==='ENTREGA'?' · presencial na entrega':' · presencial na retirada');
    const situation={CONFIRMADO:'Pagamento confirmado',PENDENTE:'Pagamento pendente',ESTORNADO:'Pagamento estornado'};
    setText('order-payment',situation[data.statusPagamento]+' · '+labels[data.formaPagamento]+' · '+money(Math.round(data.total*100))+place+amount);
    const pix=data.pix;
    const states={AGUARDANDO:'Aguardando confirmação',CONFIRMADA:'Confirmada',EXPIRADA:'Expirada',CANCELADA:'Cancelada',FALHA:'Falha'};
    setText('order-pix',pix?'Pix demonstrativo, sem valor real · '+states[pix.status]+(pix.codigoDemonstrativo
      ? ' · '+pix.codigoDemonstrativo+' · Expiração: '+new Date(pix.expiraEm).toLocaleString('pt-BR'):''):'');
    if(retry.hidden===Boolean(pix?.novaTentativaApos))retry.hidden=!pix?.novaTentativaApos;
    const disabled=retrying||!pix?.novaTentativaApos||Date.now()<Date.parse(pix.novaTentativaApos);
    if(retry.getAttribute('aria-disabled')!==String(disabled))retry.setAttribute('aria-disabled',String(disabled));
    const details=byId('payment-details');
    if(details.hidden)details.hidden=false;
  }
  retry.addEventListener('click',async()=>{
    if(permanent||retry.getAttribute('aria-disabled')!=='false')return;
    retrying=true;renderPayment(order);
    setText('pix-feedback','Solicitando cobrança demonstrativa…');
    try {
      const csrf=document.querySelector('meta[name="_csrf"]');
      const header=document.querySelector('meta[name="_csrf_header"]');
      const response=await fetch('/api/pedidos/consulta/'+encodeURIComponent(token)+'/pix',
        {method:'POST',cache:'no-store',headers:{[header.content]:csrf.content},signal:AbortSignal.timeout(10000)});
      if(!response.ok)throw new Error('Nova cobrança indisponível.');
      setText('pix-feedback','Nova cobrança solicitada.');
    }catch(error){
      setText('pix-feedback','Não foi possível confirmar a solicitação. Consulte o estado atualizado antes de tentar novamente.');
    }finally{
      if(inflight)await inflight;
      await load();
      retrying=false;
      if(order&&!permanent)renderPayment(order);
    }
  });
  const confirmDelivery=byId('confirm-delivery');
  const deliveryFeedback=byId('delivery-confirmation-feedback');
  function showDeliveryFeedback(state, message) {
    deliveryFeedback.dataset.state=state;
    deliveryFeedback.textContent=message;
  }
  async function sendDeliveryConfirmation() {
    const csrf=document.querySelector('meta[name="_csrf"]');
    const header=document.querySelector('meta[name="_csrf_header"]');
    const url='/api/pedidos/consulta/'+encodeURIComponent(token)+'/confirmar-entrega';
    const send=(name,value)=>fetch(url,{
      method:'POST',cache:'no-store',headers:{[name]:value},signal:AbortSignal.timeout(10000)
    });
    if (header?.content && csrf?.content) {
      const response=await send(header.content,csrf.content);
      if (response.status!==403) return response;
    }
    // Uma página aberta pode continuar consultando mesmo depois de perder a sessão CSRF.
    const renewal=await fetch('/api/pedidos/csrf',{cache:'no-store',signal:AbortSignal.timeout(10000)});
    if (!renewal.ok) throw new Error('Sessão indisponível');
    const fresh=await renewal.json();
    if(header)header.content=fresh.header;
    if(csrf)csrf.content=fresh.token;
    return send(fresh.header,fresh.token);
  }
  confirmDelivery.addEventListener('click',async()=>{
    if (!order?.podeConfirmarEntrega || confirmDelivery.disabled) return;
    confirmDelivery.disabled=true;
    showDeliveryFeedback('pending','Confirmando recebimento…');
    try {
      const response=await sendDeliveryConfirmation();
      if (response.status!==204) throw new Error('Confirmação indisponível');
      if (inflight) await inflight;
      clearTimer();
      order.podeConfirmarEntrega=false;
      if (order.status!=='CONCLUIDO') applyStatus('CONCLUIDO');
      confirmDelivery.hidden=true;
      showDeliveryFeedback('success','Recebimento confirmado.');
    } catch {
      if (inflight) await inflight;
      await load();
      if (order?.status==='CONCLUIDO') showDeliveryFeedback('success','Recebimento confirmado.');
      else showDeliveryFeedback('error','Não foi possível enviar a confirmação. Confira a situação e tente novamente se necessário.');
    } finally {
      confirmDelivery.disabled=false;
    }
  });
  function load(){
    clearTimer();
    if(disposed||permanent)return Promise.resolve(order);
    if(inflight)return inflight;
    if(!valid){
      permanent=true;
      byId('order-reference').textContent='Referência do pedido ausente ou inválida. Nenhum pedido foi carregado.';
      byId('current-status-label').textContent='Pedido não carregado';
      return Promise.resolve(null);
    }
    controller=new AbortController();
    const timeout=setTimeout(()=>controller?.abort(),10000);
    inflight=(async()=>{
      try {
        const response=await fetch('/api/pedidos/consulta/'+encodeURIComponent(token),{cache:'no-store',signal:controller.signal});
        if([400,404,410].includes(response.status)){permanent=true;throw new Error('Pedido não encontrado.');}
        if(!response.ok)throw new Error('Falha na consulta');
        const data=await response.json();
        if(!STATUS[data.status]||!['ENTREGA','RETIRADA'].includes(data.tipoAtendimento)||!Array.isArray(data.itens)||typeof data.jaAvaliado!=='boolean')
          throw new Error('Resposta inválida');
        if(disposed)return order;
        const previous=order;
        // Uma avaliação confirmada não pode regredir por uma resposta antiga.
        data.jaAvaliado=Boolean(data.jaAvaliado||previous?.jaAvaliado);
        const changed=!previous||previous.status!==data.status||previous.tipoAtendimento!==data.tipoAtendimento||previous.jaAvaliado!==data.jaAvaliado;
        order=data;
        if(!previous){byId('order-heading-title').textContent='Pedido registrado';renderSummary();button.disabled=false;}
        if(changed)applyStatus(order.status);
        renderPayment(order);
        if (confirmDelivery.hidden===Boolean(order.podeConfirmarEntrega)) confirmDelivery.hidden=!order.podeConfirmarEntrega;
        failures=0;if(!warning.hidden)warning.hidden=true;
        return order;
      }catch(error){
        if(disposed)return order;
        failures++;
        warning.textContent=permanent?(demo?'Pedido não encontrado. O registro demonstrativo pode ter sido removido pela política de retenção.':'Pedido não encontrado.'):'Não foi possível atualizar o acompanhamento agora. Mostrando a última situação confirmada.';
        if(permanent&&demo){
          order=null;button.disabled=true;review.disabled=true;confirmDelivery.hidden=true;retry.hidden=true;
          byId('payment-details').hidden=true;
          byId('review-feedback').hidden=true;
          byId('order-heading-title').textContent='Pedido indisponível';
          byId('order-reference').textContent='Registro não disponível. Você pode realizar uma nova simulação.';
          byId('current-status-description').textContent='Não foi possível localizar este pedido.';
          root.querySelector('.tracking-steps').style.setProperty('--tracking-progress','0');
          root.querySelectorAll('.tracking-step').forEach(el=>{el.classList.remove('is-done','is-current');el.removeAttribute('aria-current');});
          document.dispatchEvent(new CustomEvent('cafeaurora:review-status',{detail:{status:'INDISPONIVEL',jaAvaliado:false}}));
          if(layout.classList.contains('is-details'))document.dispatchEvent(new CustomEvent('cafeaurora:toggle-details'));
        }
        warning.hidden=false;
        if(!order){byId('current-status-label').textContent='Consulta indisponível';}
        return order;
      }finally{clearTimeout(timeout);controller=null;inflight=null;schedule();}
    })();
    return inflight;
  }
  document.addEventListener('visibilitychange',()=>{
    clearTimer();
    if(document.visibilityState==='visible'&&(demo||!terminal()))load();
  });
  window.addEventListener('pagehide',()=>{disposed=true;clearTimer();controller?.abort();});
  window.addEventListener('pageshow',event=>{if(event.persisted){disposed=false;if(demo||!terminal())load();}});
  window.CafeAuroraPedido=Object.freeze({getStatus:()=>order?.status || null,jaAvaliado:()=>Boolean(order?.jaAvaliado),refresh:load});
  const initialLoad = load();
  window.AuroraIntro?.waitFor(initialLoad);
})();
