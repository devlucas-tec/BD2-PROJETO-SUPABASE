---
type: "Conceito"
title: "Funções SECURITY DEFINER"
description: "Funções que rodam como o dono para fazer uma operação estreita que o RLS do usuário não permitiria."
tags: ["rls", "plpgsql", "funcoes"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "s12"
    resource: "../../src/main/sql/12_fix_rls_pedido_carrinho.sql"
    title: "12_fix_rls_pedido_carrinho.sql"
  - id: "s16"
    resource: "../../src/main/sql/16_auth_login.sql"
    title: "16_auth_login.sql"
  - id: "s17"
    resource: "../../src/main/sql/17_endurecer_pedido.sql"
    title: "17_endurecer_pedido.sql"
---

# Funções SECURITY DEFINER

Uma função `SECURITY DEFINER` roda com os privilégios de quem a criou, não de quem a chama. Ela
fura o RLS de propósito, então precisa fazer **uma coisa só**, conferir o contexto por conta
própria e fixar o `search_path` (`SET search_path = public, pg_temp`) para não executar objetos
plantados por outro schema. O `EXECUTE` é revogado de `PUBLIC` e concedido só a `app_ecommerce`.

# Funções do projeto

| Função | Problema que resolve |
| :--- | :--- |
| `pedido_contem_produto_do_vendedor` | Quebra a recursão entre as policies de `pedido` e `item_pedido`[^s12]. |
| `baixar_estoque_pedido` | O cliente não tem `UPDATE` em `produto`, mas o checkout precisa baixar o estoque. Só aceita pedido do próprio cliente e uma única vez[^s12]. |
| `cancelar_pedido` | Devolve ao estoque o que o checkout baixou, uma única vez[^s17]. |
| Consulta de credenciais do login | O login é anônimo e as policies de `usuario` não deixam ler por e-mail. A função devolve só id, hash, papel e se está ativo de **um** e-mail, sem curingas[^s16]. |

A regra geral: abrir a policy para resolver um caso exporia dados de todos; uma função estreita
expõe só o necessário. Veja [Row Level Security](./row-level-security.md).

[^s12]: [12_fix_rls_pedido_carrinho.sql](../../src/main/sql/12_fix_rls_pedido_carrinho.sql)
[^s16]: [16_auth_login.sql](../../src/main/sql/16_auth_login.sql)
[^s17]: [17_endurecer_pedido.sql](../../src/main/sql/17_endurecer_pedido.sql)
