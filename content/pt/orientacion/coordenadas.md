---
id: orientacion-coordenadas
category: orientacion
type: guide
priority: P1
read_time: 3
title: Coordenadas
tags: [coordenadas, GPS, latitude, longitude, UTM, posição, sem dados, celular]
review: sourced
sources:
  - Exército dos EUA — FM 3-25.26 Map Reading and Land Navigation, cap. 4 "Grids" (2001)
  - Universidade de New Brunswick (Geodésia) — How does GPS work? (consultado em 2026)
  - "Instituto Geográfico Nacional — Ficha do vértice geodésico 55933 (coordenadas UTM em ED50 e ETRS89), consultado em 2026"
---

# 📍 Coordenadas

Coordenadas dizem **onde você está** com precisão de metros. Servem para
voltar a um lugar, guiar alguém ou anotá-lo no mapa de papel.

## 1. Obtê-las no celular sem dados

O **GPS funciona sem cobertura nem dados**: ele só escuta os satélites.

1. Ative a **localização**. Vá para céu aberto (longe de prédios altos).
2. Abra o **GPS do OffArk** (Ferramentas → GPS), o [mapa](../usar_offark/mapas-sin-conexion.md) <!-- picto: map -->
   (toque longo na sua posição) ou outro app de mapas offline dos Pacotes.
3. Espere: sem dados, a **primeira posição** pode levar vários minutos. <!-- picto: wait -->
4. Olhe a **margem de erro** (± m). Espere ela baixar.
5. **Anote em papel** com a hora. Depois desligue a localização para poupar
   bateria ([Poupar a bateria do celular](../fuego_energia/ahorrar-bateria.md)).

No modo avião, em muitos celulares o GPS continua funcionando se você reativar
a localização. Teste **antes** com o seu.

🧰 [Ver minhas coordenadas (GPS)](tool:gps) · [Salvar este lugar nos meus pontos](tool:mapa?v=punto&gps=1)

## 2. Latitude e longitude

| | O que mede | Intervalo |
|---|---|---|
| **Latitude** | Norte ou sul do equador | 0–90° N / S |
| **Longitude** | Leste ou oeste de Greenwich | 0–180° L / O |

Escreve-se **primeiro a latitude**. Um número **negativo** é **sul** ou **oeste**.

| Formato | Exemplo (Puerta del Sol, Madri) |
|---|---|
| Graus decimais | 40,4168, −3,7038 |
| Graus, minutos, segundos | 40° 25′ 00″ N, 3° 42′ 14″ O |

| Mudança de… | Equivale a cerca de… |
|---|---|
| 1° de latitude | 111 km |
| 0,01° | 1,1 km |
| 0,0001° | 11 m |
| 1′ (minuto) | 1,85 km |
| 1″ (segundo) | 31 m |

Na longitude, as distâncias diminuem conforme você se afasta do equador.

## 3. UTM: coordenadas em metros

É a grade dos mapas topográficos. Exemplo: **30T 440300 4474250**

| Parte | Significa |
|---|---|
| **30T** | Zona (faixas de 6°) e banda |
| **440300** | X: metros para o **leste** |
| **4474250** | Y: metros para o **norte** (a partir do equador) |

- 100 em X ou em Y = **100 m**. Fácil de medir no mapa. <!-- picto: map -->
- A Espanha peninsular usa as zonas **29, 30 e 31**; as Canárias, **27–28**.
- Coloque o app no **mesmo formato** do seu mapa (Ajustes → formato de <!-- picto: map -->
  coordenadas).

## ⚠️ Não faça

- Misturar formatos ao ler ou ditar: diga sempre qual você usa.
- Usar coordenadas de um mapa antigo sem olhar o **datum** (na margem):
  os mapas espanhóis antigos em **ED50** ficam deslocados cerca de **200 m** em
  relação ao GPS (WGS84/ETRS89); em Madri, uns 110 m em X e 210 m em Y.
- Deixar o GPS ligado o dia todo se não houver como carregar o celular.

➕ Mais informações nos Pacotes: os mapas da sua zona, que abrem no [Mapa](tool:mapa) do OffArk.
