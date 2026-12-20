---
id: usar_offark-red-mesh
category: usar_offark
type: guide
priority: P1
read_time: 4
title: Rede entre celulares e avisos próximos (OffArk)
tags: [OffArk, ajuda, rede mesh, mesh, Bluetooth, mensagens, mula, avisos próximos, mural de avisos, avisos, segundo plano, notificação, bateria, modo economia, usar o app, rede entre celulares]
review: sourced
sources:
  - "Bluetooth SIG — Understanding Bluetooth Range (consultado em 2026): o alcance real depende do ambiente e do aparelho"
  - "OffArk — telas Rede entre celulares e Avisos próximos: textos do próprio app (2026)"
card:
  - "**Mensagens → Ativar a rede entre celulares**: as mensagens viajam sozinhas por Bluetooth"
  - "Deixe a **notificação fixa**: sem ela o Android para a rede entre celulares"
  - "Tire a **restrição de bateria** do OffArk (uma vez)"
  - "**Avisos próximos**: avisos públicos por perto; nada da sua casa nem dos seus esconderijos"
---

# 📶 Rede entre celulares e avisos próximos

Com a **rede entre celulares** ativada, seu celular passa mensagens para outros celulares com
OffArk que estejam por perto (uns **10–30 m**), por **Bluetooth**, sem internet nem
cobertura. Cada mensagem **passa de bolso em bolso** até chegar à sua
pessoa.

🧰 [Abrir Mensagens](tool:mensajes)

## 1. Ativar

1. Abra **Mensagens** (ou o cartão **Mensagens · rede entre celulares** do Início) → <!-- picto: none -->
   **Ativar a rede entre celulares**.
2. Dê as permissões: **Dispositivos próximos** (Bluetooth) e notificações.
   Os celulares antigos pedem a **localização**: só serve para encontrar
   celulares por perto, nunca para saber onde você está.
3. Você verá uma **notificação fixa**, "OffArk: rede entre celulares ativa". Não a tire: é ela
   que deixa a rede entre celulares funcionar com a tela apagada.

## 2. Evitar que o celular a feche

Muitos celulares fecham os apps em segundo plano. Faça isto **uma vez**:
**Ajustes da rede entre celulares → Bateria: para o celular não fechá-la**. O app mostra
os passos para a sua marca (Samsung, Xiaomi, Huawei, Oppo…).

🧰 [Bateria da rede entre celulares](tool:mensajes?v=mesh-battery) <!-- picto: battery -->

| Modo | Como funciona |
|---|---|
| **Normal** (recomendado) | Escuta sempre um pouco. Encontra celulares em segundos, mesmo no bolso |
| **Economia** | Escuta 10 segundos a cada 5 minutos. Gasta menos; as mensagens demoram mais |

Mais truques: [Economizar bateria com o OffArk](bateria-con-offark.md). <!-- picto: none -->

## 3. Enviar e acompanhar uma mensagem

Escreva a mensagem → **Enviar de celular em celular**. Ela só viaja quando se aproxima um
celular com OffArk. Acompanhe em **Enviadas**:

| Ícone | Significa |
|---|---|
| 📤 | Esperando que um celular a leve |
| 🤝 | **Alguém está levando**: você a passou para outro celular |
| 🔁 | **Está em uns N celulares** (cálculo aproximado) |
| ✅ | **Entregue**: o destinatário a abriu. Os demais apagam sua cópia |
| ⌛ | Expirada sem chegar |

Quem leva sua mensagem **não consegue lê-la** nem saber quem a envia. As <!-- picto: phone -->
**confirmações** e o **contador de cópias** podem ser desligados em **Ajustes da rede entre celulares**. Primeiro é preciso ser contatos: [Mensagens sem rede](mensajes-sin-red.md).

## 4. Avisos próximos

**Ferramentas → Avisos próximos**: avisos **públicos** e curtos que passam de celular
em celular (água, comida, perigo, procura-se, preciso de ajuda, ofereço…).

🧰 [Abrir Avisos próximos](tool:tablon)

- **Novo aviso**: até 280 caracteres. Dura uns dias (2 por padrão, no
  máximo 7). O lugar é **aproximado (~100 m)**, exato ou sem lugar.
- **Qualquer pessoa** com OffArk por perto pode lê-lo e ele vai **assinado**: seus
  contatos saberão que é você.
- **Apagar meu aviso** manda uma ordem de apagar, mas alguém pode já
  ter lido. **Ocultar este autor** tira os avisos dele do seu celular.

## ⚠️ Não faça

- Não publique nos avisos próximos **sua casa nem seus esconderijos**: ele é público.
- Não conte com que chegue rápido: pode levar horas ou dias. Combinem
  também um [ponto de encontro](../mi_plan/puntos-encuentro.md).
- Não tire a notificação fixa nem a permissão de Bluetooth se quiser
  receber.
