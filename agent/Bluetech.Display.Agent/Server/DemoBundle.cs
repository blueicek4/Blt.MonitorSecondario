using System.Security.Cryptography;
using System.Text;
using System.Text.Json;
using System.Text.Json.Nodes;
using Bluetech.Display.Agent.Aspetto;
using Bluetech.Display.Agent.Impostazioni;

namespace Bluetech.Display.Agent.Server;

/// <summary>
/// La demo senza Agent dell'app Android (menu › Modalità demo): /cliente com'è in questo Agent, con il tema, i font e un
/// cfg di esempio, da mettere negli asset dell'APK. La pagina gira come l'anteprima del back office (?anteprima=demo):
/// il conto finto lo fa lei, l'app le passa il cfg e il QR finto con postMessage. La CI la esporta a ogni build, così la
/// demo è sempre il monitor vero dello stesso commit.
/// <code>BluetechDisplayAgent --esporta-demo &lt;cartella&gt;</code>
/// </summary>
public static class DemoBundle
{
    /// <summary>Il QR del pagamento finto: porta a example.com, come quello dell'anteprima del back office.</summary>
    const string PaymentQr = "https://example.com/bluetech-display/anteprima";

    /// <summary>Le immagini delle vetrine (Server\demo, illustrazioni nostre): file, nome, punto da non tagliare, scritte dentro.</summary>
    static readonly (string File, string Name, double FocusX, bool HasText)[] Images =
    [
        ("aperitivo.jpg", "Aperitivo", 0.5, true),
        ("pizza.jpg", "Pizza", 0.67, false),
        ("caffe.jpg", "Caffè", 0.68, false),
    ];

    public static int ExportCommand(string folder, TextWriter messages)
    {
        try
        {
            Export(folder);
            messages.WriteLine($"Demo per l'app Android esportata in {Path.GetFullPath(folder)}");
            return 0;
        }
        catch (Exception ex) when (ex is IOException or UnauthorizedAccessException)
        {
            messages.WriteLine($"Non riesco a scrivere la demo in {folder}: {ex.Message}");
            return 1;
        }
    }

    /// <summary>
    /// cliente.html, aspetto/tema.js, fonts/, media/ (le immagini delle vetrine) e demo.json (cfg e QR) nella cartella,
    /// con gli stessi percorsi dell'Agent.
    /// </summary>
    public static void Export(string folder)
    {
        var utf8 = new UTF8Encoding(false);
        Directory.CreateDirectory(Path.Combine(folder, "aspetto"));
        Directory.CreateDirectory(Path.Combine(folder, "fonts"));
        Directory.CreateDirectory(Path.Combine(folder, "media"));
        File.WriteAllText(Path.Combine(folder, "cliente.html"), AgentApp.Page("cliente.html"), utf8);
        File.WriteAllText(Path.Combine(folder, "aspetto", "tema.js"), AgentApp.ThemeScript.Value, utf8);
        foreach (var name in typeof(AgentApp).Assembly.GetManifestResourceNames())
        {
            if (name.StartsWith("fonts/", StringComparison.Ordinal))
                File.WriteAllBytes(Path.Combine(folder, "fonts", name["fonts/".Length..]), AgentApp.Resource(name)!);
        }
        foreach (var image in Media())
            File.WriteAllBytes(Path.Combine(folder, "media", image.Item.Id), image.Bytes);
        File.WriteAllText(Path.Combine(folder, "demo.json"), Demo().ToJsonString(new JsonSerializerOptions { WriteIndented = true }), utf8);
    }

    /// <summary>Il cfg che riceverebbe uno schermo con stampante della cassa demo, e il QR del pagamento finto.</summary>
    internal static JsonObject Demo()
    {
        var settings = Settings();
        var cash = settings.Casse[0].Id;
        var config = ScreenConfig.Build(settings, cash, DateTime.Now, Qr);
        return new JsonObject
        {
            ["cfg"] = ScreenConfig.ForScreen(new ConfigMessage(config).ToJson(), screenOverride: null, canPrint: true),
            ["qr"] = Qr(PaymentQr),
        };
    }

    /// <summary>Le immagini come le avrebbe caricate il back office: l'id è l'impronta del contenuto più l'estensione.</summary>
    static List<(MediaItem Item, byte[] Bytes)> Media()
    {
        var media = new List<(MediaItem, byte[])>();
        foreach (var (file, name, focusX, hasText) in Images)
        {
            var bytes = AgentApp.Resource("demo/" + file) ?? throw new InvalidOperationException("Manca l'immagine demo/" + file);
            var id = Convert.ToHexString(SHA256.HashData(bytes))[..20].ToLowerInvariant() + ".jpg";
            media.Add((new MediaItem
            {
                Id = id, Nome = file, Tipo = "image/jpeg", Byte = bytes.Length, CaricatoIl = DateTimeOffset.UnixEpoch,
                Focus = new FocusPoint { X = focusX, Y = 0.5 }, HaScritte = hasText,
            }, bytes));
        }
        return media;
    }

    /// <summary>
    /// Il primo avvio dell'Agent con la modalità demo accesa (scontrino digitale e copia di carta) e una vetrina di
    /// esempio con i quattro modi di una slide: un'immagine con le sue scritte, una promozione con la foto, una di solo
    /// testo e una con il QR. Niente dati di un locale vero.
    /// </summary>
    static AgentSettings Settings()
    {
        var settings = AgentSettings.Defaults();
        settings.Installazione.Demo = true;
        var brand = settings.Marchi[0];
        brand.Identita.NomeLocale = "Il tuo locale";
        brand.Identita.Sottotitolo = "Cucina di stagione";
        var media = Media().Select(m => m.Item).ToList();
        string Image(string file) => media.Single(m => m.Nome == file).Id;
        brand.Contenuti.Media = media;
        brand.Contenuti.Promozioni =
        [
            new PromoConfig
            {
                Id = "demo1", Nome = "Pizza", Etichetta = "novita", Modello = "C", Immagine = Image("pizza.jpg"),
                Titolo = "La pizza del mese", Testo = "Bufala, pomodorini gialli e basilico fresco.",
            },
            new PromoConfig
            {
                Id = "demo2", Nome = "Dolce", Etichetta = "consiglio",
                Titolo = "Il dolce della casa", Testo = "Tiramisù preparato ogni mattina: chiedilo a fine pasto.",
            },
            new PromoConfig
            {
                Id = "demo3", Nome = "Caffè", Etichetta = "settimana", Modello = "C", Immagine = Image("caffe.jpg"),
                Titolo = "Caffè e dolce a 4 €", Testo = "Dal lunedì al venerdì, dopo pranzo.",
            },
            new PromoConfig
            {
                Id = "demo4", Nome = "Registrazione", Etichetta = "cliente", Modello = "D",
                Titolo = "Diventa cliente", Testo = "Uno sconto sulla prossima visita.",
                Qr = "https://example.com/bluetech-display/registrati", QrDidascalia = "Inquadra e registrati",
            },
        ];
        brand.Contenuti.Vetrine =
        [
            new ShowcaseConfig
            {
                Id = "demo", Nome = "Demo", Posti = [.. ShowcaseConfig.Places],
                Elementi = [new() { Id = Image("aperitivo.jpg") }, new() { Id = "demo1" }, new() { Id = "demo2" }, new() { Id = "demo3" }, new() { Id = "demo4" }],
            },
        ];
        return settings;
    }

    static string? Qr(string url)
    {
        try
        {
            return ScreenConfig.QrPng(url);
        }
        catch (Exception ex) when (ex is not OutOfMemoryException)
        {
            return null;
        }
    }
}
