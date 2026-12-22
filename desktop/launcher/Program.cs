using System.Diagnostics;
using System.Runtime.InteropServices;

internal static class Program
{
    [DllImport("user32.dll", CharSet = CharSet.Unicode)]
    private static extern int MessageBox(IntPtr owner, string text, string caption, uint type);

    private static int Main(string[] args)
    {
        try
        {
            string home = AppContext.BaseDirectory;
            string java = Path.Combine(home, "runtime", "bin", "javaw.exe");
            if (!File.Exists(java)) throw new FileNotFoundException("Le moteur Java est introuvable. Extrayez entièrement le fichier ZIP avant de lancer le programme.", java);
            var start = new ProcessStartInfo(java) { UseShellExecute = false, WorkingDirectory = home };
            start.ArgumentList.Add("-Xmx2g");
            start.ArgumentList.Add("-Dfile.encoding=UTF-8");
            start.ArgumentList.Add("-cp");
            start.ArgumentList.Add(Path.Combine(home, "lib", "*"));
            start.ArgumentList.Add("com.bydspotifymanager.app.DesktopMain");
            foreach (string argument in args) start.ArgumentList.Add(argument);
            using var process = Process.Start(start) ?? throw new IOException("Impossible de démarrer Java.");
            process.WaitForExit();
            if (process.ExitCode != 0) throw new IOException("Le programme s'est arrêté avec le code " + process.ExitCode + ". Utilisez le lanceur diagnostic pour consulter les erreurs.");
            return 0;
        }
        catch (Exception error)
        {
            MessageBox(IntPtr.Zero, error.Message, "BYD Multi Patcher", 0x10);
            return 1;
        }
    }
}
