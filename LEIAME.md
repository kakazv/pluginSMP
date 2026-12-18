# ServidorCore (Paper 26.3 / Java 25)

Plugin único com:
- **Teleportes estilo EssentialsX**: /tpa /tpahere /tpaccept /tpdeny /tpacancel /tptoggle /back /home /sethome /delhome /homes /spawn /setspawn /rtp + admin (/tp /tphere /tppos /tpall)
  - Pedido aparece no chat com botões clicáveis **[✔ ACEITAR]** e **[✖ NEGAR]**
  - Pedido expira em **30s** (config: `teleporte.expira-segundos`)
  - Contagem de **5s na tela** (título + actionbar); **cancela se o jogador levar dano**
- **Cargos ao lado do nome** (chat, TAB e acima da cabeça): /cargo
- **Sistema de clã completo**: /clan abre um menu de **criação** (nome, tag, logo, cor com prévia) ou de **manutenção** (membros, convidar, casa, fogo amigo, chat, cor, logo, descrição, sair/deletar); /cc = chat do clã
- **/trocar NOME**: o outro jogador aceita por botão no chat; abre uma janela onde cada um clica nos itens do próprio inventário para oferecer, com botões **Confirmar** e **Recusar**. Quando os dois confirmam, a troca leva **3 segundos** (qualquer mudança cancela a contagem)
- **/enderchest** (aliases /ec, /echest) abre o baú do fim direto

## Como compilar (sem instalar nada)
1. Crie um repositório no GitHub e envie esta pasta inteira (inclui `.github/workflows/build.yml`).
2. Aba **Actions** > "Compilar plugin" > espere terminar > baixe o artefato **ServidorCore** (o .jar).

## Como compilar no PC
Precisa de JDK 25 e Maven:  `mvn package`  → o jar fica em `target/`.

## Instalação
Coloque o .jar em `plugins/` do servidor Paper 26.3 (Java 25) e reinicie.

## Cargos rápido
/cargo criar admin 100 &c[Admin]
/cargo dar Fulano admin
(Também funciona por permissão: `core.cargo.admin`)

## Permissões úteis
core.admin (tp/setspawn), core.cargo.admin (/cargo), core.homes.<n> (limite de casas),
core.teleport.bypass-warmup (sem contagem), core.enderchest.others
