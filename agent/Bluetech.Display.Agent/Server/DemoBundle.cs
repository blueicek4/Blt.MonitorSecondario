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

    /// <summary>cliente.html, aspetto/tema.js, fonts/ e demo.json (cfg e QR) nella cartella, con gli stessi percorsi dell'Agent.</summary>
    public static void Export(string folder)
    {
        var utf8 = new UTF8Encoding(false);
        Directory.CreateDirectory(Path.Combine(folder, "aspetto"));
        Directory.CreateDirectory(Path.Combine(folder, "fonts"));
        File.WriteAllText(Path.Combine(folder, "cliente.html"), AgentApp.Page("cliente.html"), utf8);
        File.WriteAllText(Path.Combine(folder, "aspetto", "tema.js"), AgentApp.ThemeScript.Value, utf8);
        foreach (var name in typeof(AgentApp).Assembly.GetManifestResourceNames())
        {
            if (name.StartsWith("fonts/", StringComparison.Ordinal))
                File.WriteAllBytes(Path.Combine(folder, "fonts", name["fonts/".Length..]), AgentApp.Resource(name)!);
        }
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

    /// <summary>
    /// Il primo avvio dell'Agent con la modalità demo accesa (scontrino digitale e copia di carta) e una vetrina di
    /// esempio, solo testo: niente foto da portarsi dietro, niente dati di un locale vero.
    /// </summary>
    static AgentSettings Settings()
    {
        var settings = AgentSettings.Defaults();
        settings.Installazione.Demo = true;
        var brand = settings.Marchi[0];
        brand.Identita.NomeLocale = "Il tuo locale";
        brand.Identita.Sottotitolo = "Cucina di stagione";
        brand.Contenuti.Promozioni =
        [
            new PromoConfig
            {
                Id = "demo1", Nome = "Dolce", Etichetta = "consiglio",
                Titolo = "Il dolce della casa", Testo = "Tiramisù preparato ogni mattina: chiedilo a fine pasto.",
            },
            new PromoConfig
            {
                Id = "demo2", Nome = "Serata", Etichetta = "settimana",
                Titolo = "Giovedì sera, tigelle e crescentine", Testo = "Dalle 19:30, con i salumi e i formaggi del territorio.",
            },
            new PromoConfig
            {
                Id = "demo3", Nome = "Registrazione", Etichetta = "cliente", Modello = "D",
                Titolo = "Diventa cliente", Testo = "Uno sconto sulla prossima visita.",
                Qr = "https://example.com/bluetech-display/registrati", QrDidascalia = "Inquadra e registrati",
            },
        ];
        brand.Contenuti.Vetrine =
        [
            new ShowcaseConfig
            {
                Id = "demo", Nome = "Demo", Posti = [.. ShowcaseConfig.Places],
                Elementi = [new() { Id = "demo1" }, new() { Id = "demo2" }, new() { Id = "demo3" }],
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
