---
type: "Conceito"
title: "Object store S3 e URLs pré-assinadas"
description: "As imagens vão direto do cliente para o bucket; o banco guarda só a chave e a API assina URLs."
tags: ["s3", "storage", "issue-41"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "svc"
    resource: "../../src/main/java/br/edu/ifpb/es/daw/service/ImagemService.java"
    title: "ImagemService.java"
  - id: "s20"
    resource: "../../src/main/sql/20_produto_imagem.sql"
    title: "20_produto_imagem.sql"
  - id: "readme"
    resource: "../../README.md"
    title: "README do projeto"
---

# Object store S3 e URLs pré-assinadas

Arquivos não devem ficar no banco (incham backup e cache) nem passar pela API (ocupam memória e
banda). O fluxo usa URLs pré-assinadas[^svc]:

1. `POST /produtos/{id}/imagens/upload-url` devolve uma URL de `PUT` válida por 10 min e a chave
   `produtos/{id}/{uuid}.{ext}`. O nome do arquivo do usuário nunca entra na chave.
2. O cliente envia o arquivo direto ao bucket.
3. `POST /produtos/{id}/imagens` confere o arquivo: `HeadObject` (tipo e tamanho), os primeiros
   bytes (JPEG, PNG ou WebP de verdade) e o prefixo da chave. Inválido é apagado.
4. O banco guarda só a chave em `produto_imagem`; a URL de leitura (1 h) é gerada a cada resposta.

# Defesa em camadas

A API confere tudo, e o banco confere de novo[^s20]:

* `CHECK` de tipo, tamanho (até 5 MB) e prefixo da chave;
* gatilho que limita o produto a 5 imagens;
* RLS: `SELECT` público; `INSERT`/`DELETE` do vendedor dono ou ADMIN; `UPDATE` só ADMIN.

A API confere o dono **antes** de assinar, porque chaves S3 ignoram as políticas do Storage[^readme].

Limitação: a assinatura cobre o tipo mas não o tamanho; um arquivo grande chega ao bucket e a
confirmação o rejeita e apaga.

[^svc]: [ImagemService.java](../../src/main/java/br/edu/ifpb/es/daw/service/ImagemService.java)
[^s20]: [20_produto_imagem.sql](../../src/main/sql/20_produto_imagem.sql)
[^readme]: [README do projeto](../../README.md)
