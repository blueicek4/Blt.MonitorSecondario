using System.Text.Json.Nodes;
using Bluetech.Display.Agent.Server;
using Xunit;

namespace Bluetech.Display.Agent.Tests;

/// <summary>La demo dell'app Android: la pagina vera con quello che le serve e un cfg che la fa girare tutta.</summary>
public sealed class DemoBundleTests
{
    [Fact]
    public void The_export_has_the_page_the_theme_the_fonts_and_a_complete_demo()
    {
        var folder = Path.Combine(Path.GetTempPath(), "bluetech-demo-" + Guid.NewGuid().ToString("N"));
        try
        {
            Assert.Equal(0, DemoBundle.ExportCommand(folder, TextWriter.Null));

            var page = File.ReadAllText(Path.Combine(folder, "cliente.html"));
            Assert.Contains("anteprima", page);                    // gira come l'anteprima del back office
            Assert.Contains("/aspetto/tema.js", page);
            var theme = File.ReadAllText(Path.Combine(folder, "aspetto", "tema.js"));
            Assert.DoesNotContain("/*PALETTES*/{}", theme);         // le palette ci sono già, come le dà l'Agent
            Assert.True(File.Exists(Path.Combine(folder, "fonts", "fonts.css")));
            Assert.NotEmpty(Directory.GetFiles(Path.Combine(folder, "fonts"), "*.woff2"));

            var demo = JsonNode.Parse(File.ReadAllText(Path.Combine(folder, "demo.json")))!;
            var cfg = demo["cfg"]!;
            Assert.Equal("cfg", (string)cfg["t"]!);
            Assert.True((bool)cfg["screen"]!["receipt"]!["attivo"]!);          // lo scontrino digitale nel giro
            Assert.True((bool)cfg["screen"]!["receipt"]!["copiaCarta"]!);      // con il pulsante della copia
            var items = cfg["showcase"]!["attesa"]!["elementi"]!.AsArray();
            Assert.Equal(5, items.Count);                                       // le cinque slide, nessuna scartata
            var images = items.Select(i => (string?)i!["media"]?["src"]).OfType<string>().ToList();
            Assert.Equal(3, images.Count);                                      // le tre immagini, ognuna con il suo file
            foreach (var src in images)
                Assert.True(File.Exists(Path.Combine(folder, src.TrimStart('/'))), src);
            Assert.StartsWith("data:image/png;base64,", (string)demo["qr"]!);  // il QR del pagamento finto
        }
        finally
        {
            if (Directory.Exists(folder))
                Directory.Delete(folder, recursive: true);
        }
    }
}
