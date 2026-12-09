---
type: "Conceito"
title: "Autenticação com JWT"
description: "O login devolve um JWT assinado; o filtro valida o token e alimenta o contexto de RLS."
tags: ["jwt", "autenticacao", "issue-37"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "js"
    resource: "../../src/main/java/br/edu/ifpb/es/daw/security/JwtService.java"
    title: "JwtService.java"
  - id: "jf"
    resource: "../../src/main/java/br/edu/ifpb/es/daw/filter/JwtAuthenticationFilter.java"
    title: "JwtAuthenticationFilter.java"
  - id: "s16"
    resource: "../../src/main/sql/16_auth_login.sql"
    title: "16_auth_login.sql"
---

# Autenticação com JWT

`POST /auth/login` confere e-mail e senha e devolve um JWT assinado com HS256 (`JWT_SECRET`). O
`subject` é o id do usuário e a claim `role` é o papel[^js]. A consulta de credenciais é feita por uma função
`SECURITY DEFINER`, porque a requisição ainda é anônima[^s16].

Em cada requisição, `JwtAuthenticationFilter` valida assinatura e validade do token e grava o
usuário e o papel na sessão da requisição[^jf]. Daí eles seguem para o `set_config` de cada
transação; veja [Contexto de sessão do RLS](./contexto-de-sessao-rls.md).

# Regras

* O usuário vem **só** do token, nunca de um parâmetro ou do corpo.
* Token inválido ou vencido é 401; acesso negado pelo RLS aparece como 403 ou 404.
* Senhas ficam com hash BCrypt; o hash nunca sai da função de login.

[^js]: [JwtService.java](../../src/main/java/br/edu/ifpb/es/daw/security/JwtService.java)
[^jf]: [JwtAuthenticationFilter.java](../../src/main/java/br/edu/ifpb/es/daw/filter/JwtAuthenticationFilter.java)
[^s16]: [16_auth_login.sql](../../src/main/sql/16_auth_login.sql)
