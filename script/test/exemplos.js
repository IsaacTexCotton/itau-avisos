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

function situacaoExemplo(mudar) {
  return Object.assign({
    acesso_notificacoes: true,
    bateria_liberada: true,
    versao_sistema: 'OS1.0.11.0.UNQMIXM',
    autoteste: 'passou',
    hora_autoteste: '2026-12-10T10:00:00-03:00',
    falhas_seguidas_autoteste: 0,
    mais_antigo_esperando: ''
  }, mudar || {});
}

/** Envio do app 0.3.7 em diante (formato_envio 2): o mesmo pedido, com a situação do celular. */
function envioExemplo2(mudar, mudarSituacao) {
  return Object.assign(envioExemplo({ formato_envio: 2, versao_app: '0.3.7', situacao: situacaoExemplo(mudarSituacao) }), mudar || {});
}

/** Os contadores do formato_envio 3, dentro de situacao. */
const CONTADORES_ZERO = {
  descartados_seguranca: 0, valor_alterado: 0, remascarados: 0, retidos: 0, repetidos_ignorados: 0
};

/** Envio do app 0.4.0 em diante (formato_envio 3): a situação do formato 2 mais os contadores. */
function envioExemplo3(mudar, mudarSituacao) {
  return Object.assign(
    envioExemplo({ formato_envio: 3, versao_app: '0.4.0', situacao: situacaoExemplo(Object.assign({}, CONTADORES_ZERO, mudarSituacao)) }),
    mudar || {}
  );
}

/** Os contadores do funil de leitura do formato_envio 4, dentro de situacao. */
const CONTADORES_FUNIL_ZERO = { itau_vistas: 0, itau_sem_texto: 0, itau_resumo_ignorado: 0, pacotes_parecidos: 0 };

/** Envio do app 0.5.0 em diante (formato_envio 4): a situação do formato 3 mais o funil de leitura. */
function envioExemplo4(mudar, mudarSituacao) {
  return Object.assign(
    envioExemplo({
      formato_envio: 4,
      versao_app: '0.5.0',
      situacao: situacaoExemplo(Object.assign({}, CONTADORES_ZERO, CONTADORES_FUNIL_ZERO, mudarSituacao))
    }),
    mudar || {}
  );
}

module.exports = {
  CHAVE, avisoExemplo, envioExemplo, situacaoExemplo, envioExemplo2, envioExemplo3, envioExemplo4, CONTADORES_ZERO, CONTADORES_FUNIL_ZERO
};
