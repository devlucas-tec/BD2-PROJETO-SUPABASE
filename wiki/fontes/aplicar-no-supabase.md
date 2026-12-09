---
type: "Roteiro"
title: "Aplicar e validar no Supabase"
description: "Passos para levar os scripts, o Redis e os buckets ao Supabase e comprovar o RLS lá."
tags: ["supabase", "operacao"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "readme"
    resource: "../../README.md"
    title: "README do projeto"
  - id: "env"
    resource: "../../.env.example"
    title: ".env.example"
  - id: "rel"
    resource: "../../docs/relatorio-rls.md"
    title: "docs/relatorio-rls.md"
---

# Aplicar e validar no Supabase

1. Aplicar os scripts de `src/main/sql/` em ordem no SQL Editor; veja
   [Scripts SQL](./scripts-sql.md)[^readme].
2. Preencher o `.env` a partir do `.env.example`, com a conexão do pooler (porta 6543) e a senha de
   `app_ecommerce`[^env]. O `.env` nunca vai para o Git.
3. Rodar `docs/testes-rls.sql` como `app_ecommerce`, nunca como `postgres`, e registrar o resultado
   no relatório[^rel].
4. Criar o Redis em nuvem na mesma região do banco e apontar `REDIS_URL` (`rediss://` com TLS).
5. Criar os buckets privados `produtos-imagens` e `produtos-imagens-test`, habilitar a conexão S3 e
   preencher `S3_*`.
6. Rodar `mvn test` e a coleção Postman contra o Supabase.

[^readme]: [README do projeto](../../README.md)
[^env]: [.env.example](../../.env.example)
[^rel]: [docs/relatorio-rls.md](../../docs/relatorio-rls.md)
