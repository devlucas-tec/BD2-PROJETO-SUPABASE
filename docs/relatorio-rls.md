# Relatório de testes de RLS

Resultado da matriz de `docs/testes-rls.sql` sobre a carga de `SeedService`: **243 de 243 casos conforme o esperado, sem vazamento entre usuários**, depois do endurecimento de pedidos da issue #38 (`17_endurecer_pedido.sql`) e com a tabela `produto_imagem` da issue #41 (`20_produto_imagem.sql`).

O resultado é o mesmo **no Supabase**, conectado como `app_ecommerce` pelo pooler na porta `6543`, e no PostgreSQL local.

Os casos obrigatórios também foram repetidos **por HTTP, com JWT real de cada papel**, pela coleção `docs/postman/marketplace-bd2.postman_collection.json` (ver a seção "Testes por HTTP").

## Ambiente

| Item | Supabase (09/12/2026) | Local |
| :--- | :--- | :--- |
| Banco | PostgreSQL 17.6, região `sa-east-1` | PostgreSQL 16 |
| Scripts | `01` a `10` já aplicados; `11` a `20` aplicados em 09/12/2026, sem erro | Todos os de `src/main/sql` |
| Tabelas | 17, todas com `ENABLE` e `FORCE ROW LEVEL SECURITY`; 68 policies | Idem |
| Conexão | `app_ecommerce` pelo pooler (Supavisor), porta `6543` | `app_ecommerce` direto |
| Role | `rolbypassrls = false`, `rolsuper = false` | Idem |
| Dados | Carga de `MainSeed`: 1 admin, 3 clientes, 2 vendedores, 6 produtos, 3 pedidos cruzados | Idem |

## Resultados no Supabase

| Verificação | Resultado |
| :--- | :--- |
| Matriz `docs/testes-rls.sql` como `app_ecommerce` na porta `6543` | 243 de 243 casos conforme o esperado. Nenhum erro `22P02` pelo pooler. |
| Pasta **1. RLS por HTTP** da coleção, com a API apontando para o Supabase | 19 de 19 requisições conforme o esperado |
| `mvn test` contra o Supabase e o Redis em nuvem | 114 testes, nenhuma falha. Os 6 de `ImagemIntegrationTest` foram pulados porque os buckets ainda não existem (issue #41). |

Antes da carga, o banco do Supabase tinha restos dos testes manuais dos scripts `08` e `10`: 2 usuários, 1 categoria, 1 vendedor, 1 produto e 2 carrinhos com itens. Eles foram apagados, porque a matriz conta linhas e supõe um banco só com a carga.

## Como reproduzir

1. Aplique os scripts de `src/main/sql` em ordem numérica, em um banco sem outros dados.
2. Rode a carga:

   ```bash
   ./mvnw -DskipTests package
   java -Dloader.main=br.edu.ifpb.es.daw.main.MainSeed -jar target/crud-jpa-template-0.0.1-SNAPSHOT.jar
   ```

3. Conectado como `app_ecommerce`, execute a matriz. O script não altera o banco:

   ```bash
   psql "<url de conexão>" -f docs/testes-rls.sql
   ```

## Matriz por tabela e papel

Cada célula mostra as linhas alcançadas por **`SELECT` / `UPDATE` / `DELETE`** sem filtro nos 204 casos desta matriz. `FK` significa que a policy permitiu, mas uma FK `RESTRICT` impediu a remoção.

| Tabela | Anônimo | Cliente Ana | Vendedor Loja X | Admin |
| :--- | :--- | :--- | :--- | :--- |
| `usuario` | 0/0/0 | 1/1/0 | 1/1/0 | 6/6/FK |
| `admin` | 0/0/0 | 0/0/0 | 0/0/0 | 1/1/1 |
| `cliente` | 0/0/0 | 1/1/0 | 0/0/0 | 3/3/3 |
| `vendedor` | 0/0/0 | 0/0/0 | 1/1/0 | 2/2/FK |
| `categoria` | 3/0/0 | 3/0/0 | 3/0/0 | 3/3/FK |
| `produto` | 6/0/0 | 6/0/0 | 6/3/FK | 6/6/FK |
| `cupom` | 1/0/0 | 1/0/0 | 1/0/0 | 1/1/1 |
| `avaliacao` | 2/0/0 | 2/1/1 | 2/0/0 | 2/2/2 |
| `carrinho` | 0/0/0 | 1/1/1 | 0/0/0 | 3/0/0 |
| `item_carrinho` | 0/0/0 | 1/1/1 | 0/0/0 | 2/0/0 |
| `pedido` | 0/0/0 | 1/1/0 | 2/0/0 | 3/3/3 |
| `item_pedido` | 0/0/0 | 2/0/0 | 2/0/0 | 4/4/4 |
| `endereco` | 0/0/0 | 1/1/1 | 0/0/0 | 3/3/3 |
| `pagamento` | 0/0/0 | 1/0/0 | 0/0/0 | 3/3/3 |
| `entrega` | 0/0/0 | 1/0/0 | 2/2/0 | 3/3/3 |
| `devolucao` | 0/0/0 | 1/0/0 | 2/2/0 | 2/2/2 |
| `produto_imagem` | 2/0/0 | 2/0/0 | 2/0/1 | 2/2/2 |

`produto_imagem` recebe, só dentro da transação da matriz, um metadado de imagem no primeiro produto de cada vendedor; nada vai para o object store.

## Casos obrigatórios

`0` significa que nenhuma linha foi alcançada; `NEGADO` significa que a policy recusou o comando com erro.

| Caso | Esperado | Obtido |
| :--- | :--- | :--- |
| Cliente A lê endereço do cliente B | 0 | 0 |
| Cliente A lê pedido do cliente B | 0 | 0 |
| Cliente A lê pagamento do cliente B | 0 | 0 |
| Cliente A lê carrinho do cliente B | 0 | 0 |
| Cliente A lê dados de identidade do cliente B | 0 | 0 |
| Cliente A cadastra endereço para o cliente B | NEGADO | NEGADO |
| Cliente A cria pedido em nome do cliente B | NEGADO | NEGADO |
| Cliente aprova o próprio pagamento | 0 | 0 |
| Cliente registra pagamento já aprovado | NEGADO | NEGADO |
| Cliente aprova a própria devolução | 0 | 0 |
| Cliente altera produto de um vendedor | 0 | 0 |
| Vendedor X altera produto do vendedor Y | 0 | 0 |
| Vendedor X apaga produto do vendedor Y | 0 | 0 |
| Vendedor X cria produto em nome do vendedor Y | NEGADO | NEGADO |
| Vendedor lê pagamento de pedido com produto dele | 0 | 0 |
| Vendedor lê toda a tabela `pagamento` | 0 | 0 |
| Vendedor Y lê pedido sem produto dele | 0 | 0 |
| Admin lê pagamento de qualquer pedido | 1 | 1 |
| Admin aprova pagamento | 1 | 1 |
| Anônimo lê pedidos | 0 | 0 |
| Anônimo cria categoria | NEGADO | NEGADO |
| #38 Cliente altera `valor_total` do próprio pedido | NEGADO | NEGADO |
| #38 Cliente troca o cupom do próprio pedido | NEGADO | NEGADO |
| #38 Cliente confirma o próprio pedido | NEGADO | NEGADO |
| #38 Cliente cancela o próprio pedido | 1 | 1 |
| #38 Cliente altera preço de item do próprio pedido | 0 | 0 |
| #38 Cliente altera quantidade de item do próprio pedido | 0 | 0 |
| #38 Cliente apaga item do próprio pedido | 0 | 0 |
| #38 Cliente insere item em pedido já fechado | NEGADO | NEGADO |
| #38 Admin corrige `valor_total` de pedido | 1 | 1 |
| #38 Anônimo cria usuário `ADMIN` | NEGADO | NEGADO |
| #38 Anônimo cria usuário `CLIENTE` | 1 | 1 |
| #41 Vendedor X anexa imagem ao próprio produto | 1 | 1 |
| #41 Vendedor X anexa imagem a produto do vendedor Y | NEGADO | NEGADO |
| #41 Vendedor X apaga imagem de produto do vendedor Y | 0 | 0 |
| #41 Cliente anexa imagem | NEGADO | NEGADO |
| #41 Anônimo anexa imagem | NEGADO | NEGADO |
| #41 Chave fora da pasta do produto | ERRO 23514 | ERRO 23514 |
| #41 Tipo de arquivo não permitido | ERRO 23514 | ERRO 23514 |

## Problemas encontrados pelos testes

Corrigidos em `src/main/sql/12_fix_rls_pedido_carrinho.sql`:

1. **Recursão nas policies:** `pedido_select` e `item_pedido_select` consultavam uma à outra, e qualquer `SELECT` em `pedido` falhava com "infinite recursion detected". O bloco de validação do script `11` não acusou porque é pulado no SQL Editor, onde `postgres` tem `BYPASSRLS`.
2. **`carrinho` e `item_carrinho` sem `NULLIF`:** sessões anônimas que herdavam `''` do pooler recebiam erro `22P02` em vez de terem o acesso negado.
3. **Cliente sem permissão para baixar estoque:** `produto_update` só alcança o vendedor dono ou o ADMIN, então o checkout não conseguiria atualizar o estoque. A função `baixar_estoque_pedido` faz isso apenas para os itens de um pedido do próprio cliente, e uma única vez.

4. **Pedido fechado reescrito pelo cliente (issue #38):** a matriz mostrava que o cliente podia alterar e apagar itens do próprio pedido e alterar o próprio pedido, inclusive `valor_total`, depois do checkout. Corrigido em `src/main/sql/17_endurecer_pedido.sql`:
   - `item_pedido`: o cliente só insere itens no próprio pedido `CRIADO` e com estoque ainda não baixado (o que o checkout faz na mesma transação), pelo preço atual do produto. Alterar e apagar itens ficou com o ADMIN.
   - `pedido`: um gatilho `BEFORE UPDATE` aceita do cliente apenas a transição `CRIADO -> CANCELADO`; qualquer outra alteração levanta `42501`. A policy sozinha não bastaria, porque não enxerga a linha antiga.
   - `cancelar_pedido`: o cancelamento devolve ao estoque o que o checkout baixou, uma única vez.
   - `usuario`/`admin`: só um ADMIN cria usuário com papel `ADMIN`, já que o cadastro público roda sem contexto.

## Testes por HTTP

A coleção `docs/postman/marketplace-bd2.postman_collection.json` faz login com cada papel da carga inicial (JWT real, assinado pela API) e repete os casos obrigatórios. Com a API no ar e a carga aplicada, rode a pasta **1. RLS por HTTP** no Postman ou no Insomnia (importando a coleção) e ajuste `baseUrl`.

| Caso por HTTP | Esperado | Obtido |
| :--- | :--- | :--- |
| Login com senha errada | 401 | 401 |
| Cliente A lê pedido do cliente B | 404 | 404 |
| Cliente A lê pagamento do cliente B | 404 | 404 |
| Cliente A lista endereços | só os dela | só os dela |
| Vendedor X lê pedido com produto dele | 200 | 200 |
| Vendedor X lê pagamento desse pedido | 404 | 404 |
| Admin lê pagamento de qualquer pedido | 200 | 200 |
| Cliente aprova pagamento | 403 | 403 |
| Vendedor X edita produto do vendedor Y | 403 | 403 |
| Token adulterado | 401 | 401 |
| Anônimo lista pedidos | 401 | 401 |

A pasta **2. Roteiro de demonstração** repete os dois casos de leitura no roteiro da entrega final, ao lado do bloqueio otimista, do cache, das imagens e da vitrine.

O `404` em vez de `403` na leitura é proposital: para quem não tem acesso, o RLS faz o dado não existir, e a API não revela que ele existe. Os mesmos casos rodam automaticamente em `ApiIntegrationTest`.
