using SkiaSharp;

namespace Bluetech.Display.Agent.Aspetto;

/// <summary>
/// La copia leggera di una foto caricata: quanto basta a coprire uno schermo Full HD nel suo verso (il lato lungo almeno
/// 1920, il corto almeno 1080), mai più grande dell'originale. Una foto da telefono da 12 megapixel, decodificata da un
/// Android da cassa o da un palmare a ogni giro della vetrina, è quello che li rallenta: la copia pesa un decimo.
/// La rotazione scritta nell'EXIF diventa vera (la copia non ha EXIF), i colori passano in sRGB come li mostra il
/// browser, i PNG senza trasparenza diventano JPEG, quelli trasparenti restano PNG, le GIF non si toccano.
/// </summary>
public static class ImageReducer
{
    public const int LongSide = 1920;
    public const int ShortSide = 1080;
    /// <summary>Anche alla misura giusta, un file più pesante di così si ricomprime (un JPEG a qualità 100, un PNG di una foto).</summary>
    public const long HeavyBytes = 2L * 1024 * 1024;
    const int Quality = 85;

    public sealed record Result(byte[] Bytes, string Type, string Extension, int Width, int Height);

    /// <summary>La copia leggera, o null se l'originale va già bene (o non è una foto che si riduce).</summary>
    public static Result? Reduce(string path)
    {
        var bytes = new FileInfo(path).Length;
        using var data = SKData.Create(path);
        using var codec = data == null ? null : SKCodec.Create(data);
        if (codec == null || codec.EncodedFormat is not (SKEncodedImageFormat.Jpeg or SKEncodedImageFormat.Png or SKEncodedImageFormat.Webp)
            || codec.FrameCount > 1)
            return null;   // una GIF, un WebP animato o un file che Skia non legge: l'originale com'è

        var info = codec.Info;
        var origin = codec.EncodedOrigin;
        var turned = origin is SKEncodedOrigin.LeftTop or SKEncodedOrigin.RightTop or SKEncodedOrigin.RightBottom or SKEncodedOrigin.LeftBottom;
        int width = turned ? info.Height : info.Width, height = turned ? info.Width : info.Height;   // come si vede
        var scale = Math.Min(1.0, Math.Max((double)LongSide / Math.Max(width, height), (double)ShortSide / Math.Min(width, height)));
        if (scale >= 1 && bytes <= HeavyBytes)
            return null;
        var targetWidth = Math.Max(1, (int)Math.Round(width * scale));
        var targetHeight = Math.Max(1, (int)Math.Round(height * scale));
        int needWidth = turned ? targetHeight : targetWidth, needHeight = turned ? targetWidth : targetHeight;   // nel verso del file

        // Il JPEG si decodifica già rimpicciolito (1/2, 1/4, 1/8): meno memoria e meno tempo. Mai sotto la misura finale.
        var size = codec.GetScaledDimensions((float)scale);
        if (size.Width < needWidth || size.Height < needHeight)
            size = new SKSizeI(info.Width, info.Height);
        var opaqueSource = info.AlphaType == SKAlphaType.Opaque;
        using var srgb = SKColorSpace.CreateSrgb();
        var decodeInfo = new SKImageInfo(size.Width, size.Height, SKColorType.Rgba8888, opaqueSource ? SKAlphaType.Opaque : SKAlphaType.Premul, srgb);
        var current = new SKBitmap(decodeInfo);
        try
        {
            var decoded = codec.GetPixels(decodeInfo, current.GetPixels());
            if (decoded is not (SKCodecResult.Success or SKCodecResult.IncompleteInput))
                return null;
            // A metà alla volta finché manca meno del doppio, poi un passaggio solo, bicubico, con la rotazione: niente
            // scalettature delle riduzioni forti.
            while (current.Width >= needWidth * 2 && current.Height >= needHeight * 2)
            {
                var half = current.Resize(new SKImageInfo(current.Width / 2, current.Height / 2, current.ColorType, current.AlphaType, srgb),
                    new SKSamplingOptions(SKFilterMode.Linear, SKMipmapMode.None));
                if (half == null)
                    return null;
                current.Dispose();
                current = half;
            }
            using var target = new SKBitmap(new SKImageInfo(targetWidth, targetHeight, SKColorType.Rgba8888, decodeInfo.AlphaType, srgb));
            using (var canvas = new SKCanvas(target))
            using (var image = SKImage.FromBitmap(current))
            {
                canvas.Clear(SKColors.Transparent);
                int shownWidth = turned ? current.Height : current.Width, shownHeight = turned ? current.Width : current.Height;
                canvas.Scale((float)targetWidth / shownWidth, (float)targetHeight / shownHeight);
                canvas.Concat(Orientation(origin, current.Width, current.Height));
                canvas.DrawImage(image, 0, 0, new SKSamplingOptions(SKCubicResampler.Mitchell));
            }

            var opaque = opaqueSource || IsOpaque(target);
            var (format, type, extension) = codec.EncodedFormat == SKEncodedImageFormat.Webp
                ? (SKEncodedImageFormat.Webp, "image/webp", ".webp")
                : opaque ? (SKEncodedImageFormat.Jpeg, "image/jpeg", ".jpg") : (SKEncodedImageFormat.Png, "image/png", ".png");
            using var encoded = target.Encode(format, Quality);
            if (encoded == null || encoded.Size >= bytes)
                return null;   // niente di guadagnato: resta l'originale
            return new Result(encoded.ToArray(), type, extension, targetWidth, targetHeight);
        }
        finally
        {
            current.Dispose();
        }
    }

    /// <summary>Dai pixel del file a come si vede, secondo l'EXIF (larghezza e altezza del file).</summary>
    internal static SKMatrix Orientation(SKEncodedOrigin origin, int width, int height) => origin switch
    {
        SKEncodedOrigin.TopRight => new SKMatrix(-1, 0, width, 0, 1, 0, 0, 0, 1),        // specchiata
        SKEncodedOrigin.BottomRight => new SKMatrix(-1, 0, width, 0, -1, height, 0, 0, 1), // capovolta
        SKEncodedOrigin.BottomLeft => new SKMatrix(1, 0, 0, 0, -1, height, 0, 0, 1),       // specchiata in verticale
        SKEncodedOrigin.LeftTop => new SKMatrix(0, 1, 0, 1, 0, 0, 0, 0, 1),                // trasposta
        SKEncodedOrigin.RightTop => new SKMatrix(0, -1, height, 1, 0, 0, 0, 0, 1),         // girata di 90° in senso orario
        SKEncodedOrigin.RightBottom => new SKMatrix(0, -1, height, -1, 0, width, 0, 0, 1), // trasposta all'inverso
        SKEncodedOrigin.LeftBottom => new SKMatrix(0, 1, 0, -1, 0, width, 0, 0, 1),        // girata di 90° in senso antiorario
        _ => SKMatrix.Identity,
    };

    static bool IsOpaque(SKBitmap bitmap)
    {
        var pixels = bitmap.GetPixelSpan();
        for (var i = 3; i < pixels.Length; i += 4)
            if (pixels[i] != 255)
                return false;
        return true;
    }
}
