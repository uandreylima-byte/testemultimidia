# DiagLogger

App de diagnóstico para descobrir por que a multimídia ESSGOO (TS0001) derruba o Android Auto sem fio. Grava eventos de Bluetooth, Wi-Fi, Android Auto, RAM, CPU, bateria e temperatura em arquivos de log, e quando algo cai, salva automaticamente um recorte do logcat do sistema (mesma timestamp do evento).

## 1. Compilar (sem precisar de Android Studio)

Este projeto já tem um workflow do GitHub Actions pronto (`.github/workflows/build.yml`).

1. Suba esta pasta para um repositório no GitHub (crie um repo novo, ex. `diaglogger`, e faça upload de todos esses arquivos).
2. Vá na aba **Actions** do repositório → o build roda sozinho (ou clique em "Run workflow").
3. Quando terminar, baixe o artefato `diag-apk` (é o `app-debug.apk`) e instale no celular (precisa permitir "instalar de fontes desconhecidas").

## 2. Dar a permissão READ_LOGS (passo obrigatório, só uma vez)

Sem isso o app grava tudo, mas o "dump" do logcat (a parte mais importante pra achar a causa exata) fica vazio, porque o Android bloqueia apps comuns de ler o log do sistema. Isso só se resolve via **ADB**, uma vez só (fica valendo até você desinstalar o app):

1. No PC, instale o **ADB** (vem no "Platform Tools" do Android: https://developer.android.com/tools/releases/platform-tools).
2. Conecte o celular no PC por USB e ative a "Depuração USB" em Opções do desenvolvedor.
3. Rode no terminal:
   ```
   adb shell pm grant com.diag.logger android.permission.READ_LOGS
   ```
4. Pronto, pode desconectar o cabo.

## 3. Usar

1. Abra o app, aceite as permissões.
2. Toque em **IGNORAR ECONOMIA DE BATERIA** (importante: sem isso o Android pode matar o serviço de gravação no meio da viagem).
3. Toque em **INICIAR GRAVAÇÃO** antes de sair com o carro.
4. Dirija normalmente, deixando a multimídia conectar no Android Auto.
5. Quando notar que caiu, pode tocar em **MARCAR QUEDA AGORA** se quiser (não é obrigatório, o app já detecta sozinho).
6. Ao chegar, toque em **COMPARTILHAR LOGS** e me envie os arquivos (o `diag.log` e os `dump_*.txt`).

## 4. O que o app grava

- `diag.log`: uma linha a cada 5s com Wi-Fi (SSID, BSSID, RSSI/sinal, banda 2.4G ou 5G, velocidade, estado do supplicante), Bluetooth ligado/desligado, status do Android Auto (nativo/projeção/desconectado), RAM livre, uso de CPU, bateria (%, temperatura, se está carregando), modo de economia de energia/Doze e se a tela está ligada. Também grava na hora todo evento de conexão/desconexão de Bluetooth (ACL, pareamento, perfis A2DP/HFP) e de Wi-Fi.
- `dump_<data>_<motivo>.txt`: quando o Android Auto cai, o Wi-Fi perde a rede ou o Bluetooth desconecta (ACL), o app salva um recorte do log do sistema (logcat) filtrado por linhas de wifi/bluetooth/android auto daquele momento — é aqui que normalmente aparece o motivo técnico exato (ex: "DEAUTH", "4-way handshake timeout", "GATT disconnect", erro de supplicante etc.).

## 5. Hipóteses mais prováveis (baseado no que você já percebeu)

Como você viu o Wi-Fi cair primeiro: isso bate com o funcionamento normal desses adaptadores — o Bluetooth só serve para "acordar"/autenticar a conexão, mas o Android Auto sem fio roda por cima do Wi-Fi (é uma rede Wi-Fi Direct entre o celular e a multimídia). Se o Wi-Fi cai, a tela volta pro menu mesmo com o Bluetooth ainda ligado. Causas mais comuns nesse cenário (celular Samsung + caixinha wireless genérica):

- Economia de energia do Android/Samsung suspendendo a conexão Wi-Fi Direct em segundo plano (mesmo com o botão "ignorar otimização de bateria", o Samsung tem uma camada própria: em Configurações → Cuidado do dispositivo → Bateria → Limites de uso em segundo plano, tire o Android Auto e o app DiagLogger de "Apps que dormem/nunca dormem em segundo plano" e desligue "Adaptive Battery" para esses apps).
- Congestionamento/interferência na banda 2.4GHz (muito comum em estrada, perto de outros carros/roteadores). Se os logs mostrarem RSSI caindo e banda sempre em "2.4G", vale testar se a ESSGOO deixa forçar 5GHz.
- Firmware desatualizado do adaptador ESSGOO (verifique se existe app/update companion — às vezes esses boxes genéricos têm atualização via Wi-Fi que corrige bugs de reconexão).
- Perfis antigos de Bluetooth conflitando (esqueça o pareamento da ESSGOO no celular e pareie de novo do zero).

Os logs vão confirmar qual dessas é a real.
