---
type: "Conceito"
title: "Vitrine resiliente e CAP"
description: "A vitrine escolhe disponibilidade com uma cópia reserva marcada como desatualizada; escritas escolhem consistência."
tags: ["cap", "disponibilidade", "cache", "issue-42"]
status: stable
generated:
  by: "process:llm-wiki"
  at: 2026-12-09
sources:
  - id: "vc"
    resource: "../../src/main/java/br/edu/ifpb/es/daw/cache/VitrineCache.java"
    title: "VitrineCache.java"
  - id: "readme"
    resource: "../../README.md"
    title: "README do projeto"
  - id: "des"
    resource: "../../docs/desempenho.md"
    title: "docs/desempenho.md"
---

# Vitrine resiliente e CAP

O teorema CAP diz que, numa partição (o banco inacessível), um sistema escolhe entre responder
(disponibilidade) e responder certo (consistência). O projeto escolhe **por caso de uso**[^readme]:

| Operação | Escolha | Na falha do banco |
| :--- | :--- | :--- |
| `GET /produtos` (vitrine) | AP | Responde com a cópia reserva, marcada como desatualizada |
| `GET /produtos/{id}` | AP enquanto houver cópia | Cópia de até 10 min; depois, 503 |
| Checkout e escritas | CP | 503, sem cache |

# Cópia recente e cópia reserva

Cada listagem fica em `vitrine:{hash dos filtros}`[^vc]:

* por **60 s** é recente e servida sem ir ao banco;
* por **24 h** é reserva: se o banco falhar, a API devolve essa cópia com `X-Data-Stale: true`,
  `Warning` e `Age`;
* sem reserva, a resposta é 503, nunca uma lista vazia que pareça verdadeira.

Com o banco parado, a vitrine já consultada respondeu 200 em 2 s e o checkout respondeu 503; com
o banco de volta, tudo se atualizou sem reiniciar a API[^des].

Os 2 s vêm do tempo limite do pool; veja [Pool de conexões e tempos limite](./pool-de-conexoes.md).

[^vc]: [VitrineCache.java](../../src/main/java/br/edu/ifpb/es/daw/cache/VitrineCache.java)
[^readme]: [README do projeto](../../README.md)
[^des]: [docs/desempenho.md](../../docs/desempenho.md)
