# 🗄️ Banco de Dados II - Persistência com JDBC Puro & Row Level Security (RLS)

Este repositório contém o projeto prático da disciplina de **Banco de Dados II** do curso superior de Tecnologia em **Análise e Desenvolvimento de Sistemas (ADS)** do **IFPB**.

O objetivo central do projeto é a persistência e gerenciamento de dados utilizando **JDBC puro** integrado a um banco de dados **PostgreSQL (Supabase)**, implementando controle de acesso e isolamento de dados com **Row Level Security (RLS)** e gerenciamento transacional de contexto de sessão/tenant.

---

## 📖 Sobre o Projeto

O projeto foi migrado para uma arquitetura baseada em **JDBC nativo**, eliminando frameworks ORM/JPA para proporcionar controle total sobre as operações SQL, transações e segurança no banco. 

### Principais Destaques:
* **Isolamento via RLS (Row Level Security):** Segurança imposta no próprio banco PostgreSQL através de políticas (`CREATE POLICY`) com verificação de identidade e perfil (`app.usuario_id` e `app.usuario_role`).
* **Gerenciamento Transacional Estrito (`TransactionalDataAccess`):** Centralização de abertura de conexões, desativação de `autoCommit`, injeção das variáveis de sessão no escopo `LOCAL` (transacional), execução de queries, `commit`/`rollback` e fechamento de conexões.
* **Compatibilidade com Connection Pooling (Supabase / Supavisor / PgBouncer):** Configuração com `prepareThreshold=0` e tratamento de strings vazias com `NULLIF(..., '')` nas policies para suportar pooler em *transaction mode* na porta `6543`.
* **Desacoplamento por DAOs:** Mapeamento explícito de linhas do `ResultSet` com interfaces funcionais (`RowMapper`).
* **API HTTP com JWT:** o Spring cuida só do HTTP; todo acesso ao banco continua pelos DAOs JDBC e pelo RLS.
* **Entrega final:** bloqueio otimista, cache Redis, imagens em object store S3 e vitrine que responde com o banco fora do ar (ver [Entrega final](#-entrega-final-requisitos-decisões-e-demonstração)).

---

## 🛠️ Tecnologias Utilizadas

* **Linguagem:** Java 17+
* **Acesso a Dados:** JDBC Puro (driver PostgreSQL) com pool **HikariCP**
* **Banco de Dados:** PostgreSQL 15+ hospedado no [Supabase](https://supabase.com/)
* **Pooler / Proxy de Conexão:** PgBouncer / Supavisor (Porta 6543 - Transaction Mode)
* **API HTTP:** Spring Boot Web (só a camada HTTP, sem JPA), JWT (`jjwt`), BCrypt e Swagger (`springdoc`)
* **Cache:** Redis com o cliente Jedis
* **Object store:** protocolo S3 com o AWS SDK for Java v2 (Supabase Storage, AWS S3 ou MinIO)
* **Gerenciamento de Configurações:** Dotenv Java (`io.github.cdimascio:dotenv-java:3.2.0`)
* **Testes Automatizados:** JUnit 5, Mockito e MockMvc
* **Build Tool:** Apache Maven

---

## 🏗️ Arquitetura e Estrutura do Projeto

```
src/
├── main/
│   ├── java/br/edu/ifpb/es/daw/
│   │   ├── api/              # Controllers HTTP, DTOs e tradução de erros (RFC 7807)
│   │   ├── cache/            # Redis: ProdutoCache (cache-aside) e VitrineCache (stale-if-error)
│   │   ├── config/           # AppEnv: variáveis do ambiente ou do .env
│   │   ├── context/          # Gerenciamento de contexto da thread (TenantContext)
│   │   ├── dao/              # Interfaces DAO, RowMapper e TransactionalDataAccess
│   │   │   └── impl/         # Implementações JDBC dos DAOs (ProdutoDAOImpl, etc.)
│   │   ├── entities/         # Classes de modelo / domínio (Usuario, Produto, etc.)
│   │   ├── filter/           # JwtAuthenticationFilter: token -> TenantContext
│   │   ├── main/             # Classes executáveis de teste manual e MainSeed
│   │   ├── security/         # JWT, senhas (BCrypt) e checagem de papel
│   │   ├── service/          # Regras de negócio da API
│   │   ├── storage/          # ObjectStorageService e implementação S3
│   │   └── util/             # DatabaseConnection (pool HikariCP)
│   └── sql/                  # Scripts DDL, RLS, Grants e correções no PostgreSQL
└── test/
    └── java/br/edu/ifpb/es/daw/  # Testes de integração (ex: RlsContextIntegrationTest)
```

### 1. Camada de Persistência e Transação
* **`DatabaseConnection`:** Entrega conexões de um pool HikariCP configurado pelo `.env`, assegurando `prepareThreshold=0` e os tempos limite de conexão e de socket. Com `DB_POOL=false` volta ao `DriverManager`.
* **`TransactionalDataAccess`:** Garante que toda operação execute dentro de uma transação explícita e propague o contexto RLS antes de qualquer comando SQL via `set_config('app.usuario_id', ?, true)` e `set_config('app.usuario_role', ?, true)`. Também aplica `statement_timeout` local de 2 s.
* **`AbstractDAOImpl` & DAOs:** Implementações que recebem o callback da conexão transacional e executam comandos SQL preparados (`PreparedStatement`).

### 2. Contexto de Sessão e Autenticação
* **`TenantContext`:** Armazena a identidade do usuário autenticado (`usuarioId` e `role`) em uma variável `ThreadLocal`.
* **`JwtAuthenticationFilter`:** Filtro HTTP que valida o JWT, preenche o contexto antes da requisição e garante sua limpeza (`clear()`) no bloco `finally`. O papel vem só do token, nunca do corpo da requisição.

---

## 🔧 Configuração do Ambiente e Banco de Dados (Supabase)

### 1. Criar Role da Aplicação
No **SQL Editor** do seu projeto no Supabase, crie o papel `app_ecommerce` que será utilizado pela aplicação:

```sql
CREATE ROLE app_ecommerce WITH LOGIN PASSWORD 'sua_senha_aqui' NOSUPERUSER NOCREATEDB NOCREATEROLE;
```

### 2. Executar os Scripts SQL
Execute os scripts no **SQL Editor** rigorosamente na ordem numérica:

1. `src/main/sql/01_grants_app_ecommerce.sql`
   * Cria tabelas de identidade (`usuario`, `admin`, `cliente`, `vendedor`), ativa e força RLS, cria policies e concede permissões (GRANTs).
2. `src/main/sql/02_ddl_categoria_produto.sql`
   * Cria sequências e tabelas de catálogo (`categoria` e `produto`), índices de chaves estrangeiras e permissões.
3. `src/main/sql/03_rls_categoria_produto.sql`
   * Define as políticas de RLS para catálogo (leitura pública / vitrine; escrita restrita a vendedores donos ou admins).
4. `src/main/sql/04_fix_rls_identidade.sql`
   * Aplica correção de compatibilidade com o pooler do Supabase utilizando `NULLIF(..., '')` nas políticas de identidade.
5. `src/main/sql/05_ddl_rls_cupom_avaliacao.sql`
   * Cria sequências, tabelas e policies de `cupom` e `avaliacao` (catálogo restrito de cupons; avaliações de leitura pública assinadas pelo autor) e concede permissões.
6. `src/main/sql/06_ddl_carrinho.sql` a `10_teste_isolamento_carrinho.sql`
   * Criam `carrinho` e `item_carrinho` e suas policies. Os scripts `08` e `10` são validações.
7. `src/main/sql/11_ddl_rls_pedido_item_pedido.sql`
   * Cria `pedido` e `item_pedido` e suas policies.
8. `src/main/sql/12_fix_rls_pedido_carrinho.sql`
   * Corrige a recursão entre as policies de pedido, adiciona `NULLIF` nas policies de carrinho e cria a baixa de estoque usada pelo checkout.
9. `src/main/sql/13_ddl_rls_endereco.sql`
   * Cria `endereco` e suas policies.
10. `src/main/sql/14_ddl_pagamento_entrega_devolucao.sql` e `15_rls_pagamento_entrega_devolucao.sql`
    * Criam as tabelas de pós-venda e suas policies.
11. `src/main/sql/16_auth_login.sql`
    * Função `auth_buscar_credencial`, que permite o login sem abrir a leitura de `usuario` para anônimos.
12. `src/main/sql/17_endurecer_pedido.sql`
    * Pedido fechado não pode ser reescrito pelo cliente; cancelamento devolve o estoque (issue #38).
13. `src/main/sql/18_produto_versao.sql`
    * Coluna `versao` do bloqueio otimista de produto (issue #39).
14. `src/main/sql/19_indice_vitrine.sql`
    * Índice `(id_categoria, preco)` da vitrine (issue #42).
15. `src/main/sql/20_produto_imagem.sql`
    * Tabela `produto_imagem` com RLS, para os metadados das imagens (issue #41).

> **⚠️ Sobre os blocos de validação:** os scripts terminam com um bloco `DO $$` que testa as próprias policies. Ele é **pulado de propósito** quando executado pelo SQL Editor, porque o usuário `postgres` do Supabase tem `BYPASSRLS` e as policies nem chegam a ser avaliadas para ele. A validação efetiva do RLS está nos testes de integração, que conectam como `app_ecommerce` (ver seção de Testes).

### 3. Configurar o Arquivo `.env`
Copie o template `.env.example` para `.env` na raiz do projeto:

```bash
cp .env.example .env
```

Preencha com as credenciais do seu banco (utilize a string de conexão do pooler na porta **6543**):

```env
DB_URL=jdbc:postgresql://aws-0-sa-east-1.pooler.supabase.com:6543/postgres?prepareThreshold=0
DB_USER=app_ecommerce
DB_PASSWORD=sua_senha_aqui
```

O `.env.example` traz também, sem valores reais:
- `JWT_SECRET`, com pelo menos 32 bytes;
- `REDIS_URL`, para o cache;
- `S3_*`, para as imagens;
- os ajustes opcionais do pool e dos tempos limite.

Sem `REDIS_URL` a API funciona só com o banco; sem `S3_*`, só o upload de imagens responde 503.

> **⚠️ Importante:** O parâmetro `prepareThreshold=0` na URL de conexão é obrigatório para evitar conflitos de prepared statements reutilizados pelo PgBouncer em modo de transação.

---

## 🛡️ Políticas de Segurança (Row Level Security - RLS)

| Tabela | Operação | Regra de Acesso |
| :--- | :--- | :--- |
| **`usuario` / `cliente` / `vendedor` / `admin`** | `SELECT` / `UPDATE` | O próprio usuário (`id = app.usuario_id`) ou `ADMIN`. |
| **`usuario` / `cliente` / `vendedor` / `admin`** | `INSERT` | Público (auto-cadastro) ou via transação controlada. |
| **`usuario` / `cliente` / `vendedor` / `admin`** | `DELETE` | Exclusivo para usuários com papel `ADMIN`. |
| **`categoria`** | `SELECT` | Público (vitrine acessível por qualquer sessão/anônimo). |
| **`categoria`** | `INSERT` / `UPDATE` / `DELETE` | Exclusivo para usuários com papel `ADMIN`. |
| **`produto`** | `SELECT` | Público (vitrine acessível por qualquer sessão/anônimo). |
| **`produto`** | `INSERT` / `UPDATE` / `DELETE` | Exclusivo do vendedor dono (`id_vendedor = app.usuario_id`) ou `ADMIN`. |
| **`cupom`** | `SELECT` | `ADMIN` vê tudo; demais papéis (e anônimo) só veem cupom **utilizável**: `status = 'ATIVO'` **e** `data_expiracao >= CURRENT_DATE`. |
| **`cupom`** | `INSERT` / `UPDATE` / `DELETE` | Exclusivo para usuários com papel `ADMIN`. |
| **`avaliacao`** | `SELECT` | Público (faz parte da vitrine do produto). |
| **`avaliacao`** | `INSERT` | Só em nome próprio (`id_cliente = app.usuario_id`) ou `ADMIN`. |
| **`avaliacao`** | `UPDATE` / `DELETE` | Exclusivo do autor (`id_cliente = app.usuario_id`) ou `ADMIN`. |
| **`carrinho` / `item_carrinho`** | `SELECT` | Cliente dono ou `ADMIN`. |
| **`carrinho` / `item_carrinho`** | `INSERT` / `UPDATE` / `DELETE` | Exclusivo do cliente dono. |
| **`pedido`** | `SELECT` | Cliente dono, vendedor com produto no pedido ou `ADMIN`. |
| **`pedido`** | `INSERT` / `UPDATE` | Cliente dono ou `ADMIN`. |
| **`pedido`** | `DELETE` | Exclusivo para usuários com papel `ADMIN`. |
| **`item_pedido`** | `SELECT` | Cliente dono do pedido, vendedor do produto ou `ADMIN`. |
| **`item_pedido`** | `INSERT` / `UPDATE` / `DELETE` | Cliente dono do pedido ou `ADMIN`. |
| **`endereco`** | Todas | Cliente dono ou `ADMIN`. |
| **`pagamento`** | `SELECT` | Cliente dono do pedido ou `ADMIN`. **O vendedor não tem acesso.** |
| **`pagamento`** | `INSERT` | Cliente dono, apenas como `PENDENTE`, ou `ADMIN`. |
| **`pagamento`** | `UPDATE` / `DELETE` | Exclusivo para usuários com papel `ADMIN`. |
| **`entrega`** | `SELECT` | Cliente dono, vendedor com produto no pedido ou `ADMIN`. |
| **`entrega`** | `INSERT` / `UPDATE` | Vendedor com produto no pedido ou `ADMIN`. |
| **`entrega`** | `DELETE` | Exclusivo para usuários com papel `ADMIN`. |
| **`devolucao`** | `SELECT` | Cliente dono, vendedor com produto no pedido ou `ADMIN`. |
| **`devolucao`** | `INSERT` | Cliente dono, apenas como `SOLICITADA`, ou `ADMIN`. |
| **`devolucao`** | `UPDATE` | Vendedor com produto no pedido ou `ADMIN`. |
| **`devolucao`** | `DELETE` | Exclusivo para usuários com papel `ADMIN`. |
| **`produto_imagem`** | `SELECT` | Público, como `produto` (a URL do arquivo é assinada e temporária). |
| **`produto_imagem`** | `INSERT` / `DELETE` | Vendedor dono do produto ou `ADMIN`. |
| **`produto_imagem`** | `UPDATE` | Exclusivo para usuários com papel `ADMIN`. |

O resultado medido de cada papel, tabela e operação está em [`docs/relatorio-rls.md`](docs/relatorio-rls.md).

> **Por que `cupom` checa a data e não só o status:** a tarefa da issue #9 fala em "só veem `status = 'ATIVO'`", mas o critério de aceite exige que **cupom expirado** também não apareça. Um cupom `ATIVO` com `data_expiracao` no passado passaria pelo filtro de status e continuaria visível — por isso a policy exige as duas condições.

---

## 📦 Camada de Catálogo (`categoria`, `produto`, `cupom`, `avaliacao`)

Os DAOs de catálogo seguem o mesmo contrato dos demais: todo SQL passa por `TransactionalDataAccess`, então cada operação carrega o contexto RLS da requisição.

### Operações disponíveis

| DAO | Método | Observação |
| :--- | :--- | :--- |
| `CategoriaDAO` | CRUD (`save`, `findById`, `findAll`, `update`, `delete`, `deleteAll`) | Leitura pública; escrita exige `ADMIN`. |
| `CategoriaDAO` | `findByNome(String)` | Busca pela chave natural (`categoria.nome` é `UNIQUE`). |
| `ProdutoDAO` | CRUD | Leitura pública; escrita restrita ao vendedor dono ou `ADMIN`. |
| `ProdutoDAO` | `findByVendedor(Long)` / `findByCategoria(Long)` | Filtram pela FK, com a `Categoria` já carregada. |
| `ProdutoDAO` | `atualizarEstoque(Long, int)` | Devolve `boolean`: `false` quando o RLS nega ou o produto não existe. |
| `ProdutoDAO` | `carregarVendedor(Produto)` | Materializa o `Vendedor` sob demanda (ver abaixo). |
| `CupomDAO` | CRUD | Escrita exige `ADMIN`; leitura filtrada pelo RLS (ver tabela de policies). |
| `CupomDAO` | `findByCodigo(String)` | Chave natural (`cupom.codigo` é `UNIQUE`). O resultado **depende do papel**. |
| `CupomDAO` | `findValidoByCodigo(String)` / `findValidos()` | Só cupom utilizável, **independentemente do papel** (ver abaixo). |
| `CupomDAO` | `isExpirado(Cupom)` | Compara com `CURRENT_DATE` — a data do banco, não a da aplicação. |
| `AvaliacaoDAO` | CRUD | Leitura pública; escrita só do autor ou `ADMIN`. |
| `AvaliacaoDAO` | `findByProduto(Long)` / `findByCliente(Long)` | Filtram pela FK, mais recentes primeiro. |
| `AvaliacaoDAO` | `mediaNotasPorProduto(Long)` | `OptionalDouble` — vazio distingue "sem avaliações" de "média zero". |
| `AvaliacaoDAO` | `contarPorProduto(Long)` | Par natural da média: média sem contagem não diz nada sobre confiança. |

> `atualizarEstoque` devolve `boolean` justamente porque o RLS nega **em silêncio** no `UPDATE`: quando a linha não é do vendedor autenticado, o comando afeta 0 linhas em vez de levantar erro. O row count é o que expõe isso para a aplicação.

### Validação de cupom: por que o RLS não basta

A policy `cupom_select` já esconde cupom expirado/inativo de quem não é `ADMIN`. É tentador concluir que "se `findByCodigo` devolveu algo, o cupom vale" — e isso está errado por dois motivos:

1. **Para `ADMIN` a policy é `USING (true)`**: ele enxerga cupom vencido normalmente. Uma rotina administrativa que aplicasse desconto via `findByCodigo` aceitaria cupom expirado sem reclamar.
2. **RLS é controle de acesso, não regra de negócio.** Amarrar a validade do cupom à visibilidade faz com que qualquer ajuste futuro na policy mude silenciosamente o comportamento do checkout.

Por isso a validade é explícita e independente do papel: `findValidoByCodigo` e `findValidos` aplicam `status = 'ATIVO' AND data_expiracao >= CURRENT_DATE` no próprio SQL. É o método que a regra de negócio deve usar na hora de aplicar um desconto.

Todos usam `CURRENT_DATE` — a data do **banco**, não `LocalDate.now()`. O servidor de aplicação e o Postgres podem divergir em fuso ou em drift de relógio, e é a data do banco que as policies enxergam.

### `data_avaliacao` é preenchida explicitamente no `INSERT`

A coluna tem `DEFAULT now()`, então omiti-la funcionaria. `AvaliacaoDAOImpl` passa o valor mesmo assim, por dois motivos:

* `now()` é o relógio do **servidor de banco**. Deixar o default decidir espalha duas fontes de tempo pelo sistema (o Postgres aqui, `LocalDateTime.now()` em `Produto` e `Usuario`), e elas divergem em fuso e em drift.
* O objeto em memória ficaria com `dataAvaliacao` nulo depois do `save`, já que o valor teria nascido no banco. Quem chamou precisaria de um `findById` só para saber quando a própria avaliação foi criada.

### Estratégia de carga do `RowMapper` de `Produto`

A escolha entre **JOIN único** e **carga sob demanda** não é a mesma para as duas associações — quem decide é o RLS, não a preferência de estilo:

* **`Categoria` → JOIN único (eager, sempre).** A policy `categoria_select` é `USING (true)` e `produto.id_categoria` é `NOT NULL` com FK `ON DELETE RESTRICT`. Somando as duas coisas, o `INNER JOIN` nunca descarta um produto nem devolve categoria vazia, em nenhum contexto de tenant. Custo: três colunas a mais por linha, contra uma query extra por produto (N+1) se fosse sob demanda — o JOIN ganha com folga na listagem de vitrine, que é o caso de uso dominante.

* **`Vendedor` → carga sob demanda (lazy).** Os dados do vendedor moram em `vendedor JOIN usuario`, ambas sob `FORCE ROW LEVEL SECURITY` com policy restritiva (`id = app.usuario_id OR app.usuario_role = 'ADMIN'`). Um `INNER JOIN` até `usuario` dentro do `findAll()` seria **filtrado pelo RLS e zeraria a vitrine**: a sessão anônima e o vendedor concorrente passariam a enxergar zero produtos, e o catálogo público deixaria de existir. Trocar por `LEFT JOIN` devolveria as linhas, mas com todas as colunas do vendedor nulas — pagando o custo do JOIN para não trazer dado nenhum na maioria das requisições. Por isso o vendedor fica fora do `SELECT` do catálogo e é materializado por `carregarVendedor()`, que reusa o `VendedorDAO` e volta a passar pelo RLS.

Contrapartida assumida: `carregarVendedor()` aplicado a uma lista é N+1. É aceitável porque o caminho quente (vitrine) não carrega vendedor, e o caminho que carrega (painel da loja) opera sobre os produtos de um único vendedor. Se virar gargalo, a saída é uma carga em lote (`id IN (...)`), não trocar a estratégia por JOIN.

A FK crua (`Produto.idVendedor`) está sempre preenchida, então nada no domínio depende de o objeto `Vendedor` ter sido materializado.

### Executando os cenários de catálogo

Além da API HTTP, as classes de `main/` continuam exercitando os DAOs direto: cada bloco é a requisição que um controller faria, executada pelo `JwtAuthenticationFilter`, que é quem preenche o `TenantContext` e, portanto, quem determina o que o RLS vai permitir.

Empacote uma vez:

```bash
./mvnw -q clean package -DskipTests
```

O jar é o da API (Spring Boot). Para rodar outra classe principal, indique-a com `-Dloader.main`:

```bash
java -Dloader.main=br.edu.ifpb.es.daw.main.MainCategoriaSave -jar target/crud-jpa-template-0.0.1-SNAPSHOT.jar
```

```bash
java -Dloader.main=br.edu.ifpb.es.daw.main.MainProdutoSave -jar target/crud-jpa-template-0.0.1-SNAPSHOT.jar
```

```bash
java -Dloader.main=br.edu.ifpb.es.daw.main.MainCupomSave -jar target/crud-jpa-template-0.0.1-SNAPSHOT.jar
```

```bash
java -Dloader.main=br.edu.ifpb.es.daw.main.MainAvaliacaoSave -jar target/crud-jpa-template-0.0.1-SNAPSHOT.jar
```

Cada um monta o próprio cenário, exercita as operações sob identidades diferentes — dono, terceiro e anônimo — e remove tudo que criou ao final. `MainCupomSave` é o que mostra na prática a diferença entre `findByCodigo` (varia com o papel) e `findValidoByCodigo` (não varia).

---

## 🛒 Pedido e Pós-venda

| DAO | Método | Observação |
| :--- | :--- | :--- |
| `PedidoDAO` | CRUD, `findByCliente`, `findByVendedor`, `atualizarStatus` | O vendedor enxerga, mas não altera, os pedidos com produtos dele. |
| `PedidoDAO` | `checkout(String codigoCupom)` | Fecha a compra do usuário autenticado em uma única transação. |
| `ItemPedidoDAO` | `saveBatch`, `findByPedido` | Grava em lote; aceita a conexão do checkout. |
| `EnderecoDAO` | CRUD, `findByCliente` | Dado pessoal, restrito ao cliente dono ou `ADMIN`. |
| `PagamentoDAO` | CRUD, `findByPedido`, `atualizarStatus` | Só `ADMIN` altera o status. |
| `EntregaDAO` | CRUD, `findByPedido`, `findByCodigoRastreamento`, `atualizarStatus` | O vendedor do pedido despacha e atualiza. |
| `DevolucaoDAO` | CRUD, `findByPedido`, `findByStatus`, `atualizarStatus` | O cliente solicita; o vendedor do pedido ou o `ADMIN` decide. |

### Como o checkout funciona

Tudo acontece na mesma transação: cria o pedido, insere os itens, baixa o estoque e limpa o carrinho. Se algo falhar, nada é gravado.

* **Preço e total:** são calculados com o preço atual do produto, nunca com o valor do carrinho ou enviado pelo cliente.
* **Cliente:** vem do `TenantContext`, nunca de um parâmetro.
* **Estoque:** `produto_update` não alcança o cliente, então a baixa é feita pela função `baixar_estoque_pedido`. Ela só aceita pedidos do próprio cliente, lê os itens do pedido e não pode ser repetida.

### Carga inicial

`MainSeed` cria 1 admin, 3 clientes, 2 vendedores, categorias, produtos e pedidos cruzados. Ela não apaga nada, e rodar de novo não altera os dados:

```bash
java -Dloader.main=br.edu.ifpb.es.daw.main.MainSeed -jar target/crud-jpa-template-0.0.1-SNAPSHOT.jar
```

As contas da carga usam senhas **só de desenvolvimento**, guardadas com BCrypt. Nunca rode a carga num banco de produção.

| Papel | E-mails | Senha |
| :--- | :--- | :--- |
| `ADMIN` | `admin@seed.exemplo.local` | `Admin@Seed123` |
| `CLIENTE` | `ana@`, `bruno@` e `carla@seed.exemplo.local` | `Cliente@Seed123` |
| `VENDEDOR` | `loja.x@` e `loja.y@seed.exemplo.local` | `Vendedor@Seed123` |

---

## 🚀 Entrega final: requisitos, decisões e demonstração

### Subir tudo localmente

```bash
# Redis e um object store S3 local (MinIO) para desenvolvimento
docker run -d --name bd2-redis -p 6379:6379 redis:7
docker run -d --name bd2-minio -p 9000:9000 -e MINIO_ROOT_USER=<usuario> -e MINIO_ROOT_PASSWORD=<senha> bitnamilegacy/minio
docker exec bd2-minio mc alias set local http://localhost:9000 <usuario> <senha>
docker exec bd2-minio mc mb local/produtos-imagens local/produtos-imagens-test

# .env: DB_*, JWT_SECRET, REDIS_URL=redis://localhost:6379, S3_ENDPOINT=http://localhost:9000 e S3_* (ver .env.example)
./mvnw -DskipTests package
java -jar target/crud-jpa-template-0.0.1-SNAPSHOT.jar      # API em http://localhost:8080
```

A documentação interativa fica em `http://localhost:8080/swagger-ui.html`. No Supabase, use o Redis Cloud ou o Upstash **na mesma região do banco**, e os buckets privados `produtos-imagens` e `produtos-imagens-test` do Storage, com a conexão S3 ativada.

### Requisito, endpoint e issue

| Requisito | Endpoints | Issue | Onde comprovar |
| :--- | :--- | :--- | :--- |
| Isolamento por RLS | todos | #20, #38 | `docs/testes-rls.sql` (243 casos), `docs/relatorio-rls.md`, pasta 1 da coleção |
| API com autenticação JWT | `POST /auth/login`, `POST /clientes`, `POST /vendedores` | #37 | `ApiIntegrationTest`, Swagger |
| Catálogo e compra | `/categorias`, `/produtos`, `/carrinho`, `/checkout`, `/pedidos` | #37 | `ApiIntegrationTest` |
| Pós-venda | `/enderecos`, `/pedidos/{id}/pagamento`, `/entrega`, `/devolucoes` | #37 | `ApiIntegrationTest` |
| Bloqueio otimista (ACID) | `PUT /produtos/{id}` | #39 | `BloqueioOtimistaIntegrationTest`, roteiro passo 2 |
| Cache-aside | `GET /produtos/{id}` | #40 | `CacheIntegrationTest`, roteiro passo 3 |
| Imagens em object store | `POST /produtos/{id}/imagens/upload-url`, `POST /produtos/{id}/imagens`, `GET` e `DELETE /produtos/{id}/imagens/...` | #41 | `ImagemIntegrationTest`, roteiro passo 4 |
| Vitrine disponível e rápida (CAP) | `GET /produtos` | #42 | `CatalogoServiceCacheTest`, `PoolContextoIntegrationTest`, pasta 3 da coleção |

### RLS: o banco decide quem vê o quê (#38)

- **Problema:** a API não pode ser a única barreira. Um bug num serviço não deve expor dados de outro usuário.
- **Decisão:** toda transação leva `app.usuario_id` e `app.usuario_role`, que vêm só do JWT, e as policies com `FORCE ROW LEVEL SECURITY` filtram cada tabela. A role `app_ecommerce` não tem `BYPASSRLS`.
- **Pedido fechado:** um gatilho só aceita do cliente a transição `CRIADO -> CANCELADO`, porque a policy não enxerga a linha antiga.
- **Login:** feito por uma função `SECURITY DEFINER` que devolve só o hash e o papel de um e-mail, sem abrir `usuario` para anônimos.
- **Onde:** `src/main/sql/`, `TransactionalDataAccess`, `JwtAuthenticationFilter`.
- **Como testar:** `psql ... -f docs/testes-rls.sql` como `app_ecommerce`; pasta **1. RLS por HTTP** da coleção.

### Bloqueio otimista na edição de produto (#39)

- **Problema:** dois vendedores (ou o vendedor e um ADMIN) editam o mesmo produto a partir da mesma leitura, e a segunda gravação apaga a primeira sem aviso.
- **Decisão:** coluna `produto.versao`. O `PUT` envia a versão lida e o `UPDATE ... WHERE id_produto = ? AND versao = ?` só grava se ela ainda for a atual. Zero linhas é 409, com `versaoInformada` e `versaoAtual`.
- **Zero linhas pode ter três causas:** produto inexistente (404), RLS negou (403) ou versão velha (409). Uma sonda na mesma transação separa as três.
- **Checkout e cancelamento também incrementam a versão**, porque mudam o estoque.
- **Onde:** `18_produto_versao.sql`, `ProdutoDAOImpl.atualizar`, `CatalogoService.editarProduto`.
- **Como testar:** roteiro passo 2; `BloqueioOtimistaIntegrationTest` dispara edições simultâneas e confere que só uma grava.

### Cache-aside do detalhe de produto (#40)

- **Problema:** `GET /produtos/{id}` é muito lido e pouco alterado.
- **Decisão:** a aplicação controla o cache explicitamente (`ProdutoCache`).
  - O Redis é consultado primeiro. Na falta (MISS), o produto vem do banco e é guardado em `produto:{id}`, como JSON, por 10 minutos.
  - Depois do commit de `PUT`, `DELETE`, checkout e cancelamento, a chave é apagada.
  - Produto inexistente não é guardado.
  - O preço passa pelo JSON como decimal e volta como `BigDecimal` exato.
  - Só produto vai para o cache: ele tem leitura pública no RLS, e o cache não passa pelo RLS.
- **Redis fora do ar:** tempo limite de 200 ms; depois de uma falha, o Redis fica de lado por 5 s e a API segue pelo banco, sem 500.
- **Cabeçalho:** `X-Cache: HIT` ou `MISS`.
- **Onde:** `cache/ProdutoCache`, `cache/RedisArmazemCache`, `CatalogoService.consultarProduto`.
- **Como testar:** roteiro passo 3; `CacheIntegrationTest`, `RedisArmazemCacheTest`.

### Imagens de produto em object store S3 (#41)

- **Problema:** arquivos não devem ficar no banco nem passar pela API.
- **Decisão:** o fluxo usa URLs pré-assinadas.
  1. `POST /produtos/{id}/imagens/upload-url` devolve uma URL de `PUT` válida por 10 minutos e a chave `produtos/{id}/{uuid}.{ext}`. O nome do arquivo do usuário nunca entra na chave.
  2. O cliente envia o arquivo direto para o bucket.
  3. `POST /produtos/{id}/imagens` confere o arquivo no bucket:
     - `HeadObject` para tipo e tamanho;
     - os primeiros bytes, para confirmar que é mesmo JPEG, PNG ou WebP;
     - o prefixo da chave.

     Arquivo inválido é apagado do bucket.
  4. O banco guarda só a chave em `produto_imagem`. A URL de leitura (1 hora) é gerada a cada resposta, nunca guardada no banco nem no Redis.
- **Limites:** JPEG, PNG ou WebP, até 5 MB e até 5 imagens por produto. A API confere, e o banco confere de novo por `CHECK` e por um gatilho.
- **Acesso:** só o vendedor dono ou um ADMIN. A API confere antes de assinar qualquer URL, porque as chaves S3 ignoram as políticas do Storage, e o RLS de `produto_imagem` confere de novo ao gravar.
- **Remoção:** apagar a imagem ou o produto remove os arquivos do bucket.
- **Onde:** `storage/`, `ImagemService`, `20_produto_imagem.sql`.
- **Como testar:** roteiro passo 4; `ImagemIntegrationTest` usa o bucket `produtos-imagens-test` e apaga o que cria.

### Vitrine disponível e rápida (#42)

- **Problema:** a vitrine precisa responder rápido e continuar no ar se o banco ficar lento ou cair.
- **Pool:** o HikariCP substituiu o `DriverManager`, que abria uma conexão a cada operação e era o maior custo de latência.
- **Tempos limite de 2 s:** `connectTimeout`, espera por conexão no pool e `statement_timeout` local.
- **Cópias da vitrine:** cada listagem fica em `vitrine:{hash dos filtros}`.
  - Por 60 s a cópia é **recente** e servida sem ir ao banco.
  - Por 24 h ela é **reserva**: se o banco falhar, a API devolve essa cópia com `X-Data-Stale: true`, `Warning` e `Age`.
  - Sem reserva, a resposta é 503, nunca uma lista vazia que pareça verdadeira.
- **Paginação:** `page` e `size`, padrão 20, máximo 50.
- **Ordenação:** `ordem=preco` usa o índice `(id_categoria, preco)`. O total da página sai de um `COUNT` separado, porque `count(*) OVER ()` obrigava a ler a categoria inteira e anulava o índice.
- **Onde:** `cache/VitrineCache`, `CatalogoService.listarProdutos`, `DatabaseConnection`, `19_indice_vitrine.sql`.
- **Como testar:** pasta **3. Banco fora do ar** da coleção; `docs/explain-vitrine.sql`; `PoolContextoIntegrationTest` confere que o pool não vaza contexto de RLS entre requisições.

### ACID e CAP

- **Atomicidade e consistência no checkout:** pedido, itens, baixa de estoque e limpeza do carrinho acontecem numa única transação. Se algo falhar, nada é gravado. Estoque e preço são validados no banco, nunca no cache.
- **Isolamento:** o bloqueio otimista impede a atualização perdida sem segurar locks entre a leitura e a escrita do usuário. A baixa de estoque usa `UPDATE ... WHERE estoque >= quantidade`, então duas compras simultâneas não vendem o mesmo item.
- **Durabilidade:** só o commit do banco conta. O cache é apagado depois do commit, nunca antes, e é sempre descartável.
- **CAP por caso de uso:**

  | Operação | Escolha | Na falha do banco |
  | :--- | :--- | :--- |
  | `GET /produtos` (vitrine) | **AP**: disponibilidade e latência | Responde com a cópia reserva, marcada como desatualizada |
  | `GET /produtos/{id}` | AP enquanto houver cópia em cache | Cópia em cache até 10 min; depois, 503 |
  | Checkout e escritas | **CP**: consistência | Falha com 503 e não usa o cache |

### Resultados medidos

As medições foram feitas localmente, com 8 requisições concorrentes. O ambiente e o método estão em [`docs/desempenho.md`](docs/desempenho.md).

| Medida | Antes | Depois |
| :--- | ---: | ---: |
| Vitrine, p95 | 128,5 ms | 37,2 ms |
| Vitrine, requisições por segundo | 85 | 432 |
| Detalhe de produto, p95 | 82,7 ms | 26,0 ms |
| Página da vitrine por preço no banco (`EXPLAIN ANALYZE`, 200 mil produtos) | 37,3 ms | 0,22 ms |

"Antes" é o `DriverManager` sem cache nem índice; "depois" é o pool HikariCP com o cache Redis e o índice.

| Detalhe de produto | p50 | p95 |
| :--- | ---: | ---: |
| MISS (banco) | 10,5 ms | 32,4 ms |
| HIT (Redis) | 5,4 ms | 27,7 ms |

Com o banco parado, a vitrine já consultada respondeu 200 com `X-Data-Stale: true` em 2 s, e o checkout respondeu 503. Com o banco de volta, as respostas se atualizaram sem reiniciar a API.

### Roteiro de demonstração

Importe `docs/postman/marketplace-bd2.postman_collection.json` no Postman ou no Insomnia e ajuste `baseUrl`. Com a carga inicial aplicada e a API no ar, rode as pastas em ordem:

1. **RLS:** pasta 2, passos "1.". A cliente A não encontra o pedido do cliente B (404) e o vendedor não vê o pagamento do pedido (404).
2. **Bloqueio otimista:** passos "2.". O primeiro `PUT` com a versão lida grava; o segundo, com a mesma versão, recebe 409.
3. **Cache:** passos "3.". A primeira leitura vem com `X-Cache: MISS`, a segunda com `HIT`. Para ver a API sem Redis, pare o container do Redis e repita: 200 com `MISS`.
4. **Object store:** passos "4.". A coleção pede a URL, envia `docs/postman/exemplo.png` direto para o bucket, confirma e abre a imagem pela URL assinada. Mostre o arquivo no painel do Storage (ou no MinIO): sem assinatura, o acesso é recusado (403). A limpeza no fim apaga o produto e a imagem.
5. **Disponibilidade:** espere 60 s depois da pasta 2 e deixe o banco inacessível. Localmente, use `docker pause` no container do PostgreSQL. No Supabase, troque `DB_URL` por um host inválido e reinicie a API depois de uma consulta à vitrine. Rode a pasta 3: a vitrine responde 200 com `X-Data-Stale: true`, uma página nunca consultada responde 503 e o checkout responde 503.

A coleção usa só as senhas de desenvolvimento da carga inicial; nenhuma credencial real fica nela nem nesta documentação.

### Limitações conhecidas

- **Vitrine desatualizada durante uma falha:** é a escolha AP. Preço e estoque exibidos podem estar até 24 h atrasados enquanto o banco está fora, sempre com `X-Data-Stale`. O checkout recalcula tudo no banco.
- **Vitrine atrasada até 60 s mesmo com o banco no ar:** uma edição de produto aparece no detalhe na hora (a chave é apagada), mas a listagem pode levar até 60 s.
- **Primeira requisição com o banco travado leva 2 s:** é o tempo limite do pool antes de servir a reserva.
- **Arquivo órfão no bucket:** se o bucket falhar depois que o produto foi apagado do banco, os arquivos ficam lá e o erro vai para o log. Não há uma rotina de limpeza periódica.
- **URL de envio:** a assinatura cobre o tipo, mas não o tamanho. No Supabase, os buckets têm limite de 5 MB e recusam um arquivo maior com 413. Num bucket sem limite (o MinIO local), o arquivo chega e a confirmação o rejeita e apaga.
- **Recriar o banco não limpa o Redis nem o bucket:** as sequências recomeçam, e o cadastro de produto apaga a chave do próprio id por precaução. Em ambiente de desenvolvimento, limpe o Redis ao recriar o banco.
- **Medições locais:** banco, Redis e API estavam na mesma máquina. No Supabase a latência de rede aumenta os tempos e, em geral, o ganho do pool e do cache.

---

## 🧪 Testes e Compilação

Para compilar o projeto:
```bash
./mvnw clean compile
```

Para rodar os testes de integração de contexto e RLS:
```bash
./mvnw test
```

Os testes conectam no banco como `app_ecommerce` — uma role **sem** `BYPASSRLS`. Isso é o que dá valor às asserções: se a role tivesse `BYPASSRLS`, as policies não seriam avaliadas e os testes que afirmam *negativa* de acesso passariam por engano.

| Classe | Cobre |
| :--- | :--- |
| `RlsContextIntegrationTest` | Propagação de `app.usuario_id` / `app.usuario_role` por transação (issue #3). |
| `CatalogoDaoIntegrationTest` | DAOs de `categoria` e `produto` e a estratégia de carga do `RowMapper` (issue #8). |
| `CupomAvaliacaoRlsIntegrationTest` | Policies de `cupom` e `avaliacao` em SQL cru (issue #9), incluindo os dois critérios de aceite. |
| `CupomAvaliacaoDaoIntegrationTest` | DAOs de `cupom` e `avaliacao` (issue #10): mapeamento, agregação, carimbo de data e comportamento sob cada identidade. |
| `PedidoPosVendaIntegrationTest` | Checkout, endereço e pós-venda (issues #15 a #19), incluindo rollback e os critérios de aceite de cada issue. |
| `PedidoFechadoIntegrationTest` | Pedido fechado não pode ser reescrito pelo cliente (issue #38). |
| `JwtServiceTest` | Emissão e validação do JWT (issue #37). |
| `api.ApiIntegrationTest` | Fluxo da API por HTTP com JWT real, inclusive os casos obrigatórios de RLS (issues #37 e #20). |
| `api.BloqueioOtimistaIntegrationTest` | 409 em edição com versão antiga e edições simultâneas (issue #39). |
| `api.CacheIntegrationTest` | `MISS`/`HIT`, invalidação depois de `PUT` e checkout, vitrine em cache (issues #40 e #42). |
| `api.ImagemIntegrationTest` | Upload por URL assinada, validação, 403, limite de 5 e limpeza do bucket (issue #41). |
| `cache.ProdutoCacheTest`, `cache.RedisArmazemCacheTest` | Formato da entrada, preço exato, URL fora do cache e Redis fora do ar (issue #40). |
| `service.CatalogoServiceCacheTest` | Vitrine recente, reserva, 503 sem reserva e limite de `size` (issue #42). |
| `dao.PoolContextoIntegrationTest` | Pool sem vazamento de contexto RLS e `statement_timeout` de 2 s (issue #42). |

A matriz completa de RLS, por papel, tabela e operação, está em `docs/testes-rls.sql`.

Cada classe é **pulada** (não quebrada) quando falta o `.env` na raiz, quando as tabelas que ela testa ainda não foram criadas ou, nos testes de cache e de imagens, quando o Redis ou o object store não estão acessíveis.

Com o PostgreSQL, o Redis e o MinIO locais, a suíte roda 114 testes sem nenhum pulado: os 106 de persistência e API e os 8 de `WikiOkfTest`.

> ⚠️ **Mergear o PR não aplica o DDL.** Os scripts de `src/main/sql/` precisam ser executados no SQL Editor do Supabase. Enquanto isso não acontece, os testes das tabelas correspondentes ficam pulados e o build passa verde sem ter verificado nada — confira a contagem de testes, não só o `BUILD SUCCESS`.

---

## 📚 Wiki do projeto (LLM Wiki)

O diretório [`wiki/`](wiki/index.md) reúne os conceitos de Banco de Dados II tratados nos laboratórios: RLS e contexto de sessão, funções `SECURITY DEFINER`, JDBC e transações, ACID, bloqueio otimista, índices, pool de conexões, cache-aside, CAP e object store. Cada página aponta para o script ou a classe que aplica o conceito.

* **Padrão:** LLM Wiki. O código, os scripts SQL e os relatórios de `docs/` são as fontes brutas; um LLM lê essas fontes e mantém as páginas. As regras de manutenção (ingerir, consultar e revisar) estão em [`wiki/AGENTS.md`](wiki/AGENTS.md).
* **Formato:** OKF 0.3 (Open Knowledge Format). Cada página é Markdown com frontmatter YAML (`type`, `title`, `description`, `sources`...), com índices por pasta e um [`log.md`](wiki/log.md) datado.
* **Comece por:** [`wiki/index.md`](wiki/index.md).
* **Validação:** `WikiOkfTest` roda com `mvn test` e confere frontmatter, notas de rodapé, índices, log e links, inclusive os que apontam para o código. Se um script ou uma classe citada for renomeada, o teste falha.

---

## 🗺️ Modelo de Dados Conceitual

O modelo conceitual do e-commerce foi concebido na disciplina de Banco de Dados I e serve como base para as entidades e tabelas implementadas:

![Modelo Conceitual](./modelo-conceitual.png)

* [🔗 Visualizar diagrama original no editor brModelo Web](https://app.brmodeloweb.com/#!/publicview/69a720f96431b763534360b3)

---

## 👥 Equipe do Projeto

* **Lucas Barbosa**
* **Paulo Moura**
* **Valdênio Pantaleão**

Estudantes de Análise e Desenvolvimento de Sistemas (ADS) — **IFPB**