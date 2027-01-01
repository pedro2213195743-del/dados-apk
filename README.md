# 🎲 Dados

App de dados premium para Android: dados en 3D real sobre una mesa de casino, con física.

## Cómo lanzar

- **Agita el teléfono**: los dados se revuelven dentro de la mesa mientras agitas y caen al parar
- **Desliza** el dedo sobre la mesa para lanzarlos en esa dirección
- **Toca** la mesa o el botón **LANZAR**

## Efectos

- Dados cúbicos en 3D con perspectiva e iluminación: giran en el aire, ruedan arista sobre arista y caen sobre una cara (el resultado es la cara de arriba)
- Física: rebotes contra el borde de madera, choques entre dados y saltos
- Sombras dinámicas según la altura de cada dado
- Sonidos sintetizados: golpes en madera, choques entre dados, caída en el tapete, whoosh y campanita de resultado (con paneo estéreo)
- Vibración háptica en cada golpe
- Resultado animado con total; **¡DOBLES!**, **¡TRIPLES!** o **¡JACKPOT!** con confeti y brillo dorado
- De 1 a 6 dados, botón de silencio, ajustes guardados

## Descargar

Descarga [`Dados.apk`](https://github.com/pedro2213195743-del/dados-apk/raw/main/Dados.apk) e instálalo en tu teléfono
(permite "instalar apps de orígenes desconocidos"). Requiere Android 5.0+.

## Compilar

Sin Gradle, solo con el Android SDK (build-tools 34 y platform android-34):

```bash
python3 tools/gen_sounds.py   # (opcional) regenera los sonidos en res/raw/
./build.sh
```
