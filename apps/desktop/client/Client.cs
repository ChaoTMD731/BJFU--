// 智慧林草 · 桌面客户端启动器
// 作用：托管本地 web/ 静态资源，并把 /api/* 代理到后端，然后打开 Edge 应用窗口。
// 编译：csc /target:exe /out:LinCaoClient.exe /codepage:65001 Client.cs
using System;
using System.Collections.Generic;
using System.Diagnostics;
using System.IO;
using System.Net;
using System.Net.Sockets;
using System.Security.Cryptography;
using System.Text;
using System.Threading;

internal static class Client
{
    private static string root;
    private static string webRoot;
    private static string backend = "http://127.0.0.1:8080";
    private const string AccessHeader = "X-Lincao-Access";
    private const string SecurityCodeName = "非局域网访问身份验证安全码";
    private static bool requireAccessCode;
    private static string accessCode;
    private static string lanBackend;
    private static string lanCertificateSha256;
    private static bool connectedThroughLan;
    private static int port = 5599;
    private static string edgePath;
    private static TcpListener listener;

    private static readonly Dictionary<string, string> Mime = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase)
    {
        { ".html", "text/html; charset=utf-8" },
        { ".js", "text/javascript; charset=utf-8" },
        { ".css", "text/css; charset=utf-8" },
        { ".json", "application/json; charset=utf-8" },
        { ".png", "image/png" },
        { ".jpg", "image/jpeg" },
        { ".jpeg", "image/jpeg" },
        { ".webp", "image/webp" },
        { ".svg", "image/svg+xml" },
        { ".ico", "image/x-icon" },
        { ".woff", "font/woff" },
        { ".woff2", "font/woff2" },
        { ".csv", "text/csv; charset=utf-8" },
        { ".txt", "text/plain; charset=utf-8" },
    };

    private static void Main(string[] args)
    {
        Console.OutputEncoding = Encoding.UTF8;
        ServicePointManager.SecurityProtocol |= SecurityProtocolType.Tls12;
        root = AppDomain.CurrentDomain.BaseDirectory;
        webRoot = Path.Combine(root, "web");
        ReadConfig();

        if (!File.Exists(Path.Combine(webRoot, "index.html")))
        {
            Console.WriteLine("[错误] 找不到 web 目录：" + webRoot);
            Console.WriteLine("请确认解压完整，web 与 LinCaoClient.exe 在同一层。");
            Pause();
            return;
        }

        if (lanBackend != null && lanCertificateSha256 != null &&
            Probe(lanBackend + "/actuator/health", true, 1800))
        {
            backend = lanBackend;
            connectedThroughLan = true;
            Console.WriteLine("[连接] 已找到局域网内的后端，可直接使用业务账号登录。");
        }
        if (requireAccessCode && !connectedThroughLan)
        {
            if (new Uri(backend).Scheme != Uri.UriSchemeHttps)
            {
                Console.WriteLine("[错误] 非局域网访问需要有效的 HTTPS 后端地址。");
                Pause();
                return;
            }
            accessCode = ReadAccessCode();
            if (string.IsNullOrEmpty(accessCode))
            {
                Console.WriteLine("[提示] 请向项目组长领取" + SecurityCodeName + "并重新打开客户端。");
                Pause();
                return;
            }
        }

        try
        {
            try
            {
                listener = StartListener(port);
            }
            catch (SocketException ex)
            {
                if (ex.SocketErrorCode != SocketError.AddressAlreadyInUse)
                {
                    throw;
                }
                listener = StartListener(0);
                int availablePort = ((IPEndPoint)listener.LocalEndpoint).Port;
                Console.WriteLine("[提示] 端口 " + port + " 已占用，改用 " + availablePort + "。");
                port = availablePort;
            }
        }
        catch (Exception ex)
        {
            Console.WriteLine("[错误] 端口 " + port + " 启动失败：" + ex.Message);
            Console.WriteLine("请检查是否有其它程序占用，或修改 config.ini 里的 port。");
            Pause();
            return;
        }

        Thread accept = new Thread(AcceptLoop) { IsBackground = true };
        accept.Start();

        string url = "http://127.0.0.1:" + port + "/";
        Console.WriteLine("========================================");
        Console.WriteLine(" 智慧林草系统 · 客户端");
        Console.WriteLine(" 本地界面：" + url);
        Console.WriteLine(" 后端地址：" + backend);
        Console.WriteLine(" 关闭本窗口即退出客户端");
        Console.WriteLine("========================================");
        Console.WriteLine();

        if (connectedThroughLan || Probe(backend + "/actuator/health", false, 3500))
        {
            Console.WriteLine("[就绪] 后端已连接。");
        }
        else
        {
            Console.WriteLine(requireAccessCode
                ? "[连接未就绪] 请确认组长已启动后端。安全码有误时，请重开客户端重新输入。"
                : "[等待后端] 请启动后端服务，或检查 config.ini 的 backend 地址。");
        }

        if (Array.IndexOf(args, "--no-browser") < 0)
        {
            OpenWindow(url);
        }

        while (true)
        {
            Thread.Sleep(1000);
        }
    }

    private static TcpListener StartListener(int requestedPort)
    {
        TcpListener server = new TcpListener(IPAddress.Loopback, requestedPort);
        server.ExclusiveAddressUse = true;
        server.Start();
        return server;
    }

    private static void ReadConfig()
    {
        string file = Path.Combine(root, "config.ini");
        if (!File.Exists(file))
        {
            return;
        }
        foreach (string raw in File.ReadAllLines(file, Encoding.UTF8))
        {
            string line = raw.Trim();
            if (line.Length == 0 || line.StartsWith("#") || line.StartsWith(";") || line.StartsWith("["))
            {
                continue;
            }
            int eq = line.IndexOf('=');
            if (eq <= 0)
            {
                continue;
            }
            string key = line.Substring(0, eq).Trim().ToLowerInvariant();
            string value = line.Substring(eq + 1).Trim();
            if (key == "backend" && value.Length > 0)
            {
                Uri address;
                if (Uri.TryCreate(value, UriKind.Absolute, out address)
                    && (address.Scheme == Uri.UriSchemeHttp || address.Scheme == Uri.UriSchemeHttps)
                    && address.UserInfo.Length == 0 && address.Query.Length == 0 && address.Fragment.Length == 0)
                {
                    backend = address.AbsoluteUri.TrimEnd('/');
                }
                else
                {
                    Console.WriteLine("[提示] backend 地址格式无效，使用默认本机地址。");
                }
            }
            else if (key == "port")
            {
                int p;
                if (int.TryParse(value, out p) && p > 1024 && p < 65535)
                {
                    port = p;
                }
            }
            else if (key == "edge")
            {
                edgePath = value;
            }
            else if (key == "requireaccesscode")
            {
                bool.TryParse(value, out requireAccessCode);
            }
            else if (key == "lanbackend")
            {
                Uri address;
                IPAddress ip;
                if (Uri.TryCreate(value, UriKind.Absolute, out address) && address.Scheme == Uri.UriSchemeHttps &&
                    address.AbsolutePath == "/" && address.UserInfo.Length == 0 && address.Query.Length == 0 &&
                    address.Fragment.Length == 0 && IPAddress.TryParse(address.Host, out ip) && IsPrivateIPv4(ip))
                {
                    lanBackend = address.GetLeftPart(UriPartial.Authority);
                }
            }
            else if (key == "lancertificatesha256" && value.Length == 64)
            {
                lanCertificateSha256 = value.ToUpperInvariant();
            }
        }
    }

    private static bool IsPrivateIPv4(IPAddress address)
    {
        byte[] ip = address.GetAddressBytes();
        return ip.Length == 4 && (ip[0] == 127 || ip[0] == 10 || (ip[0] == 172 && ip[1] >= 16 && ip[1] <= 31) ||
            (ip[0] == 192 && ip[1] == 168));
    }

    private static string ReadAccessCode()
    {
        string configured = Environment.GetEnvironmentVariable("LINCAO_SHARE_CODE");
        if (!string.IsNullOrWhiteSpace(configured))
        {
            return configured.Trim();
        }
        if (Console.IsInputRedirected)
        {
            return null;
        }

        Console.Write(SecurityCodeName + "（向项目组长领取）：");
        StringBuilder value = new StringBuilder();
        ConsoleKeyInfo key;
        while ((key = Console.ReadKey(true)).Key != ConsoleKey.Enter)
        {
            if (key.Key == ConsoleKey.Backspace && value.Length > 0)
            {
                value.Length--;
            }
            else if (!char.IsControl(key.KeyChar) && value.Length < 128)
            {
                value.Append(key.KeyChar);
            }
        }
        Console.WriteLine();
        return value.ToString().Trim();
    }

    private static void ConfigureBackendRequest(HttpWebRequest request, bool forLan)
    {
        request.Proxy = null;
        request.AllowAutoRedirect = false;
        if (forLan)
        {
            request.ServerCertificateValidationCallback = (sender, certificate, chain, errors) =>
            {
                if (certificate == null)
                {
                    return false;
                }
                using (var x509 = new System.Security.Cryptography.X509Certificates.X509Certificate2(certificate))
                using (SHA256 sha256 = SHA256.Create())
                {
                    return DateTime.Now >= x509.NotBefore && DateTime.Now <= x509.NotAfter &&
                        BitConverter.ToString(sha256.ComputeHash(x509.RawData)).Replace("-", "") == lanCertificateSha256;
                }
            };
        }
        else if (!string.IsNullOrEmpty(accessCode))
        {
            request.Headers[AccessHeader] = accessCode;
        }
    }

    private static bool Probe(string url, bool forLan, int timeoutMs)
    {
        try
        {
            HttpWebRequest request = (HttpWebRequest)WebRequest.Create(url);
            request.Timeout = timeoutMs;
            request.ReadWriteTimeout = timeoutMs;
            ConfigureBackendRequest(request, forLan);
            using (HttpWebResponse response = (HttpWebResponse)request.GetResponse())
            {
                return response.StatusCode == HttpStatusCode.OK &&
                    response.ContentType.StartsWith("application/", StringComparison.OrdinalIgnoreCase);
            }
        }
        catch
        {
            return false;
        }
    }

    private static void OpenWindow(string url)
    {
        string edge = edgePath;
        if (string.IsNullOrEmpty(edge))
        {
            string[] candidates =
            {
                Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFilesX86), @"Microsoft\Edge\Application\msedge.exe"),
                Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), @"Microsoft\Edge\Application\msedge.exe"),
                Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.ProgramFiles), @"Google\Chrome\Application\chrome.exe"),
                Path.Combine(Environment.GetFolderPath(Environment.SpecialFolder.LocalApplicationData), @"Google\Chrome\Application\chrome.exe"),
            };
            foreach (string candidate in candidates)
            {
                if (File.Exists(candidate))
                {
                    edge = candidate;
                    break;
                }
            }
        }

        try
        {
            if (!string.IsNullOrEmpty(edge) && File.Exists(edge))
            {
                Process.Start(new ProcessStartInfo(edge)
                {
                    Arguments = "--app=" + url + " --window-size=1440,900",
                    UseShellExecute = false,
                });
            }
            else
            {
                Process.Start(new ProcessStartInfo(url) { UseShellExecute = true });
            }
        }
        catch (Exception ex)
        {
            Console.WriteLine("[提示] 自动打开浏览器失败：" + ex.Message);
            Console.WriteLine("请手动在浏览器打开：" + url);
        }
    }

    private static void Pause()
    {
        Console.WriteLine("按回车键退出…");
        Console.ReadLine();
    }

    private static void AcceptLoop()
    {
        while (true)
        {
            try
            {
                TcpClient client = listener.AcceptTcpClient();
                Thread thread = new Thread(() => Handle(client)) { IsBackground = true };
                thread.Start();
            }
            catch (Exception ex)
            {
                // 单次 accept 失败不能让接收循环退出，否则后续所有请求都会超时（HTTP 000）
                Log("accept 失败: " + ex.Message);
                Thread.Sleep(50);
            }
        }
    }

    private static void Log(string message)
    {
        try
        {
            File.AppendAllText(Path.Combine(root, "client.log"),
                DateTime.Now.ToString("yyyy-MM-dd HH:mm:ss") + " " + message + Environment.NewLine, Encoding.UTF8);
        }
        catch
        {
            // 日志失败不影响主流程
        }
    }

    private static void Handle(TcpClient client)
    {
        using (client)
        {
            try
            {
                client.ReceiveTimeout = 15000;
                client.SendTimeout = 15000;
                NetworkStream stream = client.GetStream();
                string header = ReadHeader(stream);
                if (header == null)
                {
                    return;
                }

                string[] lines = header.Split(new[] { "\r\n" }, StringSplitOptions.None);
                string[] requestLine = lines[0].Split(' ');
                if (requestLine.Length < 2)
                {
                    return;
                }
                string method = requestLine[0];
                string target = requestLine[1];
                if (target.StartsWith("http://") || target.StartsWith("https://"))
                {
                    Uri absolute = new Uri(target);
                    target = absolute.PathAndQuery;
                }

                Dictionary<string, string> headers = new Dictionary<string, string>(StringComparer.OrdinalIgnoreCase);
                for (int i = 1; i < lines.Length; i++)
                {
                    int colon = lines[i].IndexOf(':');
                    if (colon > 0)
                    {
                        headers[lines[i].Substring(0, colon).Trim()] = lines[i].Substring(colon + 1).Trim();
                    }
                }

                byte[] body = ReadBody(stream, headers);

                Log("收到 " + method + " " + target + " 头长度=" + header.Length + " body=" + body.Length);
                if (target.StartsWith("/api/") || target.StartsWith("/actuator/"))
                {
                    Proxy(stream, method, target, headers, body);
                }
                else
                {
                    ServeStatic(stream, method, target);
                }
            }
            catch (Exception ex)
            {
                // 单个请求失败不影响其它请求
                Log("请求失败: " + ex.ToString());
            }
        }
    }

    private static string ReadHeader(NetworkStream stream)
    {
        using (MemoryStream buffer = new MemoryStream())
        {
            uint lastFourBytes = 0;
            while (buffer.Length < 64 * 1024)
            {
                int value = stream.ReadByte();
                if (value < 0)
                {
                    return null;
                }
                buffer.WriteByte((byte)value);
                lastFourBytes = (lastFourBytes << 8) | (uint)value;
                if (lastFourBytes == 0x0D0A0D0A)
                {
                    return Encoding.UTF8.GetString(buffer.ToArray());
                }
            }
        }
        return null;
    }

    private static byte[] ReadBody(NetworkStream stream, Dictionary<string, string> headers)
    {
        string lengthText;
        if (!headers.TryGetValue("Content-Length", out lengthText))
        {
            return new byte[0];
        }
        int length;
        if (!int.TryParse(lengthText, out length) || length <= 0)
        {
            return new byte[0];
        }
        byte[] body = new byte[length];
        int offset = 0;
        while (offset < length)
        {
            int read = stream.Read(body, offset, length - offset);
            if (read <= 0)
            {
                break;
            }
            offset += read;
        }
        return body;
    }

    private static void Proxy(NetworkStream stream, string method, string target,
                              Dictionary<string, string> headers, byte[] body)
    {
        HttpWebRequest request = (HttpWebRequest)WebRequest.Create(backend + target);
        request.Method = method;
        request.Timeout = 15000;
        ConfigureBackendRequest(request, connectedThroughLan);

        // 只转发白名单头：HttpWebRequest 对 User-Agent/Referer 等受限头会抛异常，
        // 未捕获会导致连接被直接关闭（curl 表现为 HTTP 000）。
        request.UserAgent = "LinCaoClient/1.0";
        foreach (KeyValuePair<string, string> pair in headers)
        {
            string key = pair.Key;
            if (key.Equals("Host", StringComparison.OrdinalIgnoreCase)
                || key.Equals("Connection", StringComparison.OrdinalIgnoreCase)
                || key.Equals("Content-Length", StringComparison.OrdinalIgnoreCase)
                || key.Equals("Accept-Encoding", StringComparison.OrdinalIgnoreCase)
                || key.Equals(AccessHeader, StringComparison.OrdinalIgnoreCase))
            {
                continue;
            }
            if (key.Equals("Accept", StringComparison.OrdinalIgnoreCase))
            {
                request.Accept = pair.Value;
            }
            else if (key.Equals("Content-Type", StringComparison.OrdinalIgnoreCase))
            {
                request.ContentType = pair.Value;
            }
            else if (key.Equals("Authorization", StringComparison.OrdinalIgnoreCase))
            {
                request.Headers["Authorization"] = pair.Value;
            }
            else if (key.StartsWith("X-", StringComparison.OrdinalIgnoreCase)
                     || key.Equals("Idempotency-Key", StringComparison.OrdinalIgnoreCase))
            {
                request.Headers[key] = pair.Value;
            }
        }
        try
        {
            if (body.Length > 0)
            {
                request.ContentLength = body.Length;
                using (Stream requestStream = request.GetRequestStream())
                {
                    requestStream.Write(body, 0, body.Length);
                }
            }
            using (HttpWebResponse response = (HttpWebResponse)request.GetResponse())
            {
                Log("后端响应 " + (int)response.StatusCode + " len=" + response.ContentLength);
                WriteResponse(stream, response);
                Log("已写回客户端 " + target);
            }
        }
        catch (WebException ex)
        {
            using (HttpWebResponse response = ex.Response as HttpWebResponse)
            {
                if (response != null)
                {
                    WriteResponse(stream, response);
                }
                else
                {
                    byte[] message = Encoding.UTF8.GetBytes(
                        "{\"code\":\"CLIENT_0503\",\"message\":\"后端暂时不可用，请确认服务已启动后重试\"}");
                    WriteRaw(stream, "503 Service Unavailable", "application/json; charset=utf-8", message);
                }
            }
        }
    }

    private static void WriteResponse(NetworkStream stream, HttpWebResponse response)
    {
        using (Stream input = response.GetResponseStream())
        {
            MemoryStream buffer = new MemoryStream();
            if (input != null)
            {
                input.CopyTo(buffer);
            }
            string contentType = response.ContentType;
            if (string.IsNullOrEmpty(contentType))
            {
                contentType = "application/octet-stream";
            }
            WriteRaw(stream, (int)response.StatusCode + " " + response.StatusDescription, contentType, buffer.ToArray(), response);
        }
    }

    private static void ServeStatic(NetworkStream stream, string method, string target)
    {
        if (method != "GET" && method != "HEAD")
        {
            WriteRaw(stream, "405 Method Not Allowed", "text/plain; charset=utf-8",
                Encoding.UTF8.GetBytes("Method Not Allowed"));
            return;
        }

        string path = target;
        int query = path.IndexOf('?');
        if (query >= 0)
        {
            path = path.Substring(0, query);
        }
        path = Uri.UnescapeDataString(path);
        if (path == "/" || path.Length == 0)
        {
            path = "/index.html";
        }

        string relative = path.TrimStart('/').Replace('/', Path.DirectorySeparatorChar);
        string full = Path.GetFullPath(Path.Combine(webRoot, relative));
        string fullRoot = Path.GetFullPath(webRoot).TrimEnd(Path.DirectorySeparatorChar)
            + Path.DirectorySeparatorChar;

        if (!full.StartsWith(fullRoot, StringComparison.OrdinalIgnoreCase))
        {
            WriteRaw(stream, "403 Forbidden", "text/plain; charset=utf-8", Encoding.UTF8.GetBytes("Forbidden"));
            return;
        }

        if (!File.Exists(full))
        {
            // SPA 路由回退
            full = Path.Combine(webRoot, "index.html");
            if (!File.Exists(full))
            {
                WriteRaw(stream, "404 Not Found", "text/plain; charset=utf-8", Encoding.UTF8.GetBytes("Not Found"));
                return;
            }
        }

        byte[] content = File.ReadAllBytes(full);
        string extension = Path.GetExtension(full);
        string mime;
        if (!Mime.TryGetValue(extension, out mime))
        {
            mime = "application/octet-stream";
        }
        WriteRaw(stream, "200 OK", mime, content);
    }

    private static void WriteRaw(NetworkStream stream, string status, string contentType, byte[] body)
    {
        WriteRaw(stream, status, contentType, body, null);
    }

    private static void WriteRaw(NetworkStream stream, string status, string contentType, byte[] body,
                                 HttpWebResponse source)
    {
        StringBuilder head = new StringBuilder();
        head.Append("HTTP/1.1 ").Append(status).Append("\r\n");
        head.Append("Content-Type: ").Append(contentType).Append("\r\n");
        head.Append("Content-Length: ").Append(body.Length).Append("\r\n");
        head.Append("Cache-Control: no-store\r\n");

        if (source != null)
        {
            string disposition = source.Headers["Content-Disposition"];
            if (!string.IsNullOrEmpty(disposition))
            {
                head.Append("Content-Disposition: ").Append(disposition).Append("\r\n");
            }
            string reportId = source.Headers["X-Report-Id"];
            if (!string.IsNullOrEmpty(reportId))
            {
                head.Append("X-Report-Id: ").Append(reportId).Append("\r\n");
            }
        }

        head.Append("Connection: close\r\n\r\n");
        byte[] headBytes = Encoding.ASCII.GetBytes(head.ToString());
        stream.Write(headBytes, 0, headBytes.Length);
        if (body.Length > 0)
        {
            stream.Write(body, 0, body.Length);
        }
        stream.Flush();
    }
}
