'use strict';
// Exemplos inventados. Nenhum valor, nome ou cartão real.

const CHAVE = 'c'.repeat(128);

function avisoExemplo(mudar) {
  return Object.assign({
    id: '9f2c4e' + '0'.repeat(54) + 'a71b',
    sequencia: 123,
    origem: 'com.itau',
    hora_itau: '2026-12-10T14:32:05-03:00',
    hora_chegada: '2026-12-10T14:32:07-03:00',
    titulo: 'Compra aprovada',
    texto: 'Compra de R$ 45,90 aprovada no cartão final ****, em PADARIA CENTRAL.'
  }, mudar || {});
}

function envioExemplo(mudar) {
  return Object.assign({
    formato_envio: 1,
    chave: CHAVE,
    versao_app: '0.1.0',
    pendentes_no_celular: 0,
    avisos: [avisoExemplo()]
  }, mudar || {});
}

module.exports = { CHAVE, avisoExemplo, envioExemplo };
