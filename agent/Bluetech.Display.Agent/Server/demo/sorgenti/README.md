# Immagini della demo

Le tre immagini delle vetrine della demo (`../pizza.jpg`, `../aperitivo.jpg`, `../caffe.jpg`) sono illustrazioni
disegnate qui in SVG, senza foto di terzi: si possono distribuire nell'APK e nell'Agent senza licenze da controllare.

Per cambiarle si modifica l'HTML e si rigenerano a 1920×1080 (Node con Playwright e Chromium, poi JPEG qualità 84):

```bash
node render.js                      # scrive pizza.png, aperitivo.png, caffe.png qui accanto
python3 -c "from PIL import Image; [Image.open(n + '.png').convert('RGB').save('../' + n + '.jpg', quality=84, optimize=True, progressive=True) for n in ('pizza', 'aperitivo', 'caffe')]"
rm *.png
```

Al posto delle illustrazioni vanno bene anche foto vere, purché i diritti siano nostri: stessi nomi, 16:9.
