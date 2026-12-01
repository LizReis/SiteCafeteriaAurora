/* Etapa 7: H2 temporário, Chromium real e Pix exclusivamente demonstrativo. */
const { chromium } = require('playwright');
const { spawn } = require('node:child_process');
const { randomBytes } = require('node:crypto');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const assert = require('node:assert/strict');

const root = path.resolve(__dirname, '..');
const dir = fs.mkdtempSync(path.join(os.tmpdir(), 'aurora-pagamentos-'));
const base = 'http://127.0.0.1:18085';
const password = randomBytes(32).toString('hex');
const jar = path.join(root, 'target/cafe-aurora-0.0.1-SNAPSHOT.jar');
let server;
let browser;

async function start(...pix) {
  const log = fs.openSync(path.join(dir, 'server.log'), 'a');
  server = spawn(path.join(process.env.JAVA_HOME, 'bin/java'), [
    '-jar', jar, '--server.address=127.0.0.1', '--server.port=18085', '--spring.profiles.active=dev',
    '--spring.datasource.url=jdbc:h2:file:' + path.join(dir, 'db'),
    '--cafe.pix.modo=DEMONSTRACAO', '--cafe.pix.intervalo=1s', '--cafe.pix.verificacao-ms=250', ...pix
  ], { cwd: root, env: { ...process.env, CAFE_ADMIN_PASSWORD: password }, stdio: ['ignore', log, log] });
  fs.closeSync(log);
  for (let i = 0; i < 160; i++) {
    if (server.exitCode !== null) throw Error('Servidor encerrou. Veja ' + dir);
    try { if ((await fetch(base + '/api/produtos')).ok) return; } catch {}
    await new Promise(resolve => setTimeout(resolve, 250));
  }
  throw Error('Tempo de inicialização excedido. Veja ' + dir);
}

async function stop() {
  if (server?.exitCode === null) await new Promise(resolve => {
    server.once('exit', resolve);
    server.kill('SIGTERM');
  });
}

(async () => {
  await start('--cafe.pix.atraso=2s', '--cafe.pix.agendador=false');
  browser = await chromium.launch({ executablePath: process.env.CHROMIUM_PATH || '/usr/bin/chromium', args: ['--no-sandbox'] });
  const page = await browser.newPage({ reducedMotion: 'reduce' });
  const admin = await browser.newPage({ reducedMotion: 'reduce' });
  await page.clock.install();
  const errors = [];
  page.on('pageerror', error => errors.push(error.message));
  admin.on('pageerror', error => errors.push(error.message));

  async function login() {
    await admin.goto(base + '/admin/login');
    await admin.locator('[name=username]').fill('admin');
    await admin.locator('[name=password]').fill(password);
    await admin.locator('button[type=submit]').click();
    await admin.waitForURL('**/admin');
  }

  const consulta = ref => base + '/api/pedidos/consulta/' + ref;
  const painel = p => base + '/admin/pedidos/' + p.id;
  const recebimento = admin.locator('form[action$="/pagamento"] button');
  const preparar = admin.locator('option[value=EM_PREPARO]');
  const concluir = admin.locator('option[value=CONCLUIDO]');
  const aviso = page.locator('#tracking-update-warning');

  async function checkout(method, delivery = false, cash) {
    await page.goto(base + '/cardapio-cafe');
    await page.locator('[data-product-id]').first().locator('button').last().click();
    await page.goto(base + '/finalizar-pedido');
    await page.locator('[name=nome]').fill('Cliente de Teste');
    await page.locator('[name=telefone]').fill('11999999999');
    await page.locator('[name=email]').fill('cliente@example.com');
    await page.locator('#delivery-type').selectOption(delivery ? 'entrega' : 'retirada');
    if (delivery) {
      for (const [name, value] of Object.entries({ cep: '01310000', endereco: 'Av Paulista', numero: '100', bairro: 'Bela Vista' }))
        await page.locator('[name=' + name + ']').fill(value);
    }
    await page.locator('[name=pagamento][value=' + method + ']').check();
    assert.equal(await page.locator('#troco-para').isVisible(), method === 'dinheiro');
    assert.equal(await page.getByText('Número do cartão:').count(), 0);
    if (cash) await page.locator('#troco-para').fill(cash);
    await page.locator('#confirm-order').click();
    await page.waitForURL('**/pedido-confirmado.html#pedido=*');
    const ref = new URLSearchParams(new URL(page.url()).hash.slice(1)).get('pedido');
    const response = await page.request.get(consulta(ref));
    assert.equal(response.status(), 200);
    assert.equal(response.headers()['cache-control'], 'no-store');
    return response.json();
  }

  async function status(novo) {
    await admin.locator('[name=status]').selectOption(novo);
    await admin.locator('form[action$="/status"] button').click();
    await admin.locator('.admin-alert.success').waitFor();
  }

  await login();
  const pix = await checkout('pix');
  await page.getByText(/Pix demonstrativo, sem valor real/).waitFor();
  assert.equal(pix.pix.status, 'AGUARDANDO');
  assert.equal(pix.statusPagamento, 'PENDENTE');
  assert.equal(pix.pix.referencia, undefined);
  assert.equal(pix.historicoFinanceiro, undefined);
  assert.equal((await page.request.post(consulta(pix.referencia) + '/pix')).status(), 403);
  await admin.goto(painel(pix));
  assert.equal(await preparar.count(), 0);
  assert.equal(await recebimento.count(), 0);
  assert(await admin.getByText('O preparo depende da confirmação do Pix.').isVisible());
  assert(await page.locator('#review-order-button').isDisabled());

  // Mantém o navegador aberto e retoma uma cobrança persistida após reiniciar o Java.
  await page.locator('#toggle-confirmed-details').click();
  await page.route('**/api/pedidos/consulta/*', route => route.abort());
  await page.evaluate(() => window.CafeAuroraPedido.refresh());
  assert(await aviso.isVisible());
  const layout = await page.locator('.confirmed-layout').getAttribute('class');
  await stop();
  await start('--cafe.pix.atraso=2s');
  // Aguarda o agendador real antes de avançar o relógio virtual do navegador.
  let pagamentoRecuperado;
  for (let i = 0; i < 40; i++) {
    const response = await fetch(consulta(pix.referencia));
    assert.equal(response.status, 200);
    pagamentoRecuperado = await response.json();
    if (pagamentoRecuperado.statusPagamento === 'CONFIRMADO') break;
    await new Promise(resolve => setTimeout(resolve, 250));
  }
  assert.equal(pagamentoRecuperado.statusPagamento, 'CONFIRMADO');
  await page.unroute('**/api/pedidos/consulta/*');
  const confirmado = page.getByText(/Pagamento confirmado · Pix/);
  // Avança o backoff virtual em etapas para o I/O real do polling responder.
  for (let i = 0; i < 65 && !(await confirmado.isVisible()); i++) {
    await page.clock.runFor(1000);
    await page.waitForTimeout(50);
  }
  await confirmado.waitFor();
  assert(!(await aviso.isVisible()));
  assert.equal(await page.locator('.confirmed-layout').getAttribute('class'), layout);
  assert.equal(await page.evaluate(() => window.CafeAuroraPedido.getStatus()), 'RECEBIDO');
  assert(await page.locator('#review-order-button').isDisabled());

  await login();
  await admin.goto(painel(pix));
  assert.equal(await admin.locator('#financial-history li').count(), 2);
  await status('EM_PREPARO');
  await status('PRONTO');
  await status('CONCLUIDO');
  await page.evaluate(() => window.CafeAuroraPedido.refresh());
  assert(await page.locator('#review-order-button').isEnabled());

  const cash = await checkout('dinheiro', false, '100');
  assert.equal(cash.troco, 100 - cash.total);
  assert.equal(cash.formaPagamento, 'DINHEIRO');
  await page.getByText(/Troco de/).waitFor();
  await admin.goto(painel(cash));
  await status('EM_PREPARO');
  await status('PRONTO');
  assert.equal(await concluir.count(), 0);
  await recebimento.click();
  assert(await admin.locator('#financial-history [data-event=RECEBIMENTO_PRESENCIAL]').getByText(/admin/).isVisible());
  await status('CONCLUIDO');

  const card = await checkout('debito', true);
  assert.equal(card.formaPagamento, 'CARTAO_DEBITO');
  await page.getByText(/presencial na entrega/).waitFor();
  await admin.goto(painel(card));
  await status('EM_PREPARO');
  await status('PRONTO');
  await status('EM_ENTREGA');
  assert.equal(await concluir.count(), 0);
  await recebimento.click();
  await status('CONCLUIDO');

  await stop();
  await start('--cafe.pix.aprovacao-automatica=false', '--cafe.pix.expiracao=4s');
  const expira = await checkout('pix');
  const retry = page.locator('#retry-pix');
  await retry.waitFor({ timeout: 20000 });
  assert(await page.getByText(/Pix demonstrativo, sem valor real · Expirada/).isVisible());
  const requisicao = page.waitForResponse(r => r.url() === consulta(expira.referencia) + '/pix' && r.request().method() === 'POST');
  await retry.click();
  assert.equal((await requisicao).status(), 200);
  await page.getByText(/DEMONSTRACAO-SEM-VALOR-2/).waitFor();
  assert.equal((await (await page.request.get(consulta(expira.referencia))).json()).id, expira.id);
  assert(await page.locator('#review-order-button').isDisabled());

  for (const width of [1366, 768, 390]) {
    await page.setViewportSize({ width, height: 900 });
    assert(await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth));
  }
  assert.deepEqual(errors, []);
  console.log('E2E Etapa 7 OK: Pix, reinício, expiração, troco, cartão presencial, segurança, rede e responsividade. Evidências:', dir);
})().catch(error => {
  console.error(error, '\nEvidências:', dir);
  process.exitCode = 1;
}).finally(async () => {
  try { await browser?.close(); } finally { await stop(); }
});
