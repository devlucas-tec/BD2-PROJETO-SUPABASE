---
type: "Conceito"
title: "Checkout transacional e ACID"
description: "Pedido, itens, baixa de estoque e limpeza do carrinho acontecem numa única transação."
tags: ["acid", "transacao", "checkout"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "readme"
    resource: "../../README.md"
    title: "README do projeto"
  - id: "s12"
    resource: "../../src/main/sql/12_fix_rls_pedido_carrinho.sql"
    title: "12_fix_rls_pedido_carrinho.sql"
  - id: "cs"
    resource: "../../src/main/java/br/edu/ifpb/es/daw/dao/impl/PedidoDAOImpl.java"
    title: "PedidoDAOImpl.java"
---

# Checkout transacional e ACID

O checkout é o caso de uso que mais exige as propriedades ACID[^readme][^cs].

* **Atomicidade:** cria o pedido, insere os itens, baixa o estoque e limpa o carrinho. Se algo
  falhar, o `ROLLBACK` desfaz tudo.
* **Consistência:** preço e total vêm do preço atual do produto no banco, nunca do carrinho nem
  do corpo da requisição. O cliente vem do contexto da sessão, nunca de um parâmetro. `CHECK`
  (`estoque >= 0`, `valor_total >= 0`) segura o que escapar da aplicação.
* **Isolamento:** a baixa usa `UPDATE ... WHERE estoque >= quantidade`. Duas compras simultâneas
  do último item não vendem o mesmo item: a segunda afeta zero linhas e falha.
* **Durabilidade:** só o commit conta. O cache é apagado depois do commit, nunca antes.

# Estoque com RLS

O cliente não tem `UPDATE` em `produto`, então a baixa é feita por `baixar_estoque_pedido`, que
lê os itens do próprio pedido e marca `estoque_baixado` para não repetir[^s12]. Veja
[Funções SECURITY DEFINER](./funcoes-security-definer.md).

# Na falha do banco

Escritas são **CP**: sem banco, o checkout responde 503 e não usa nenhuma cópia em cache. Veja
[Vitrine resiliente e CAP](./vitrine-resiliente-e-cap.md).

[^readme]: [README do projeto](../../README.md)
[^s12]: [12_fix_rls_pedido_carrinho.sql](../../src/main/sql/12_fix_rls_pedido_carrinho.sql)
[^cs]: [PedidoDAOImpl.java](../../src/main/java/br/edu/ifpb/es/daw/dao/impl/PedidoDAOImpl.java)
