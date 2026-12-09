---
type: "Conceito"
title: "Cache-aside com Redis"
description: "O detalhe de produto é lido do Redis primeiro e do banco na falta; a chave é apagada após o commit."
tags: ["cache", "redis", "issue-40"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "pc"
    resource: "../../src/main/java/br/edu/ifpb/es/daw/cache/ProdutoCache.java"
    title: "ProdutoCache.java"
  - id: "rc"
    resource: "../../src/main/java/br/edu/ifpb/es/daw/cache/RedisArmazemCache.java"
    title: "RedisArmazemCache.java"
  - id: "readme"
    resource: "../../README.md"
    title: "README do projeto"
---

# Cache-aside com Redis

No *cache-aside* a aplicação controla o cache explicitamente: o banco não sabe que ele existe[^pc].

1. `GET /produtos/{id}` consulta `produto:{id}` no Redis. Se existe (**HIT**), responde.
2. Na falta (**MISS**), lê do banco e grava a chave como JSON por 10 minutos.
3. Depois do commit de `PUT`, `DELETE`, checkout e cancelamento, a chave é apagada.

O cabeçalho `X-Cache` mostra `HIT` ou `MISS`.

# Decisões

* **Só produto vai para o cache.** O cache não passa pelo RLS; produto tem leitura pública, então
  servir a cópia a qualquer um não vaza nada. Pedido ou endereço em cache vazariam[^readme].
* **Apagar depois do commit**, nunca antes: apagar antes deixa outra requisição recarregar o
  valor velho entre a remoção e o commit.
* **Produto inexistente não é guardado**, e o preço volta do JSON como `BigDecimal` exato.
* **Redis fora do ar não derruba a API:** tempo limite de 200 ms e, depois de uma falha, o Redis
  fica de lado por 5 s e tudo segue pelo banco[^rc].

Medidas (p50): MISS 10,5 ms, HIT 5,4 ms. Veja [Medições de desempenho](../fontes/desempenho.md).

[^pc]: [ProdutoCache.java](../../src/main/java/br/edu/ifpb/es/daw/cache/ProdutoCache.java)
[^rc]: [RedisArmazemCache.java](../../src/main/java/br/edu/ifpb/es/daw/cache/RedisArmazemCache.java)
[^readme]: [README do projeto](../../README.md)
