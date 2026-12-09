---
type: "Conceito"
title: "Pedido fechado e gatilhos"
description: "Um gatilho BEFORE UPDATE impede o cliente de reescrever um pedido depois do checkout."
tags: ["rls", "gatilho", "pedido", "issue-38"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "s17"
    resource: "../../src/main/sql/17_endurecer_pedido.sql"
    title: "17_endurecer_pedido.sql"
  - id: "rel"
    resource: "../../docs/relatorio-rls.md"
    title: "Relatório de testes de RLS"
---

# Pedido fechado e gatilhos

A matriz de testes mostrou que as policies originais de `pedido` e `item_pedido` deixavam o
próprio comprador alterar `valor_total`, cupom e data do pedido, mexer no preço e na quantidade
dos itens e apagar itens de um pedido já fechado[^rel].

# Por que a policy não basta

`USING` e `WITH CHECK` veem a linha, mas não a comparação entre a linha antiga e a nova. "Só o
status pode mudar, e só de CRIADO para CANCELADO" é uma regra sobre `OLD` e `NEW`, e isso só um
gatilho enxerga[^s17].

# Decisão (script 17)

* **Gatilho `BEFORE UPDATE` em `pedido`:** para quem não é ADMIN, a única alteração aceita é
  `CRIADO -> CANCELADO`. As demais levantam `42501`, o mesmo código de uma negativa do RLS.
* **`item_pedido`:** o cliente só insere itens no próprio pedido `CRIADO`, com o estoque ainda
  não baixado e pelo preço atual do produto. Alterar e apagar ficou com o ADMIN.
* **Cancelamento** chama `cancelar_pedido`; veja [Funções SECURITY DEFINER](./funcoes-security-definer.md).
* **Cadastro público** não cria mais usuário ADMIN.

Os scripts aplicados não foram reescritos: as correções usam `ALTER POLICY` e
`CREATE OR REPLACE`, porque mudar uma migração já aplicada não corrige os bancos existentes.

[^s17]: [17_endurecer_pedido.sql](../../src/main/sql/17_endurecer_pedido.sql)
[^rel]: [Relatório de testes de RLS](../../docs/relatorio-rls.md)
