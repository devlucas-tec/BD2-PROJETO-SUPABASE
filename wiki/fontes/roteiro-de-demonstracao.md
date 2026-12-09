---
type: "Roteiro"
title: "Roteiro de demonstração"
description: "Sequência da coleção Postman que mostra RLS, bloqueio otimista, cache, object store e banco fora do ar."
tags: ["demonstracao", "postman"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "col"
    resource: "../../docs/postman/marketplace-bd2.postman_collection.json"
    title: "Coleção Postman"
  - id: "readme"
    resource: "../../README.md"
    title: "README do projeto"
---

# Roteiro de demonstração

Importe a coleção no Postman ou no Insomnia, ajuste `baseUrl` e rode as pastas em ordem[^col][^readme]:

1. **RLS:** a cliente A não encontra o pedido do cliente B (404) e o vendedor não vê o pagamento.
2. **Bloqueio otimista:** o segundo `PUT` com a mesma versão recebe 409.
3. **Cache:** primeira leitura `X-Cache: MISS`, segunda `HIT`.
4. **Object store:** pede a URL, envia `docs/postman/exemplo.png` ao bucket, confirma e abre a
   imagem pela URL assinada; sem assinatura, 403.
5. **Disponibilidade:** com o banco inacessível, a vitrine responde 200 com `X-Data-Stale: true`,
   uma página nunca consultada responde 503 e o checkout responde 503.

A coleção usa só as senhas de desenvolvimento da carga inicial.

[^col]: [Coleção Postman](../../docs/postman/marketplace-bd2.postman_collection.json)
[^readme]: [README do projeto](../../README.md)
