using System.Collections.Concurrent;
using System.Net.WebSockets;
using System.Text;
using System.Text.Json;

const int MaxBytes = 16 * 1024;
var builder = WebApplication.CreateBuilder(args);
builder.WebHost.UseUrls("http://0.0.0.0:14445");
var app = builder.Build();
app.UseWebSockets(new WebSocketOptions { KeepAliveInterval = TimeSpan.FromSeconds(20) });
var players = new ConcurrentDictionary<int, Player>();
var nextId = 0;

app.MapGet("/", () => Results.Ok(new { name = "DuAnMaHiHi", status = "running", websocket = "/ws" }));
app.MapGet("/health", () => Results.Ok(new { status = "ok", onlinePlayers = players.Count }));
app.Map("/ws", async context =>
{
    if (!context.WebSockets.IsWebSocketRequest) { context.Response.StatusCode = 400; return; }
    using var socket = await context.WebSockets.AcceptWebSocketAsync();
    var id = Interlocked.Increment(ref nextId);
    var player = new Player(id, socket);
    players[id] = player;
    try
    {
        var snapshot = players.Values.Where(p => p.Id != id).Select(p => new { id = p.Id, x = p.X, y = p.Y, name = p.Name }).ToArray();
        await player.Send(JsonSerializer.Serialize(new { type = "welcome", id, players = snapshot }));
        await Broadcast(JsonSerializer.Serialize(new { type = "spawn", id, x = 0f, y = 0f, name = player.Name }), id);
        using var stream = new MemoryStream();
        var buffer = new byte[4096];
        while (socket.State == WebSocketState.Open && !context.RequestAborted.IsCancellationRequested)
        {
            stream.SetLength(0);
            WebSocketReceiveResult result;
            do
            {
                result = await socket.ReceiveAsync(new ArraySegment<byte>(buffer), context.RequestAborted);
                if (result.MessageType == WebSocketMessageType.Close) return;
                if (result.MessageType != WebSocketMessageType.Text) continue;
                if (stream.Length + result.Count > MaxBytes)
                {
                    await socket.CloseAsync(WebSocketCloseStatus.MessageTooBig, "Message too large", CancellationToken.None);
                    return;
                }
                stream.Write(buffer, 0, result.Count);
            } while (!result.EndOfMessage);
            if (result.MessageType != WebSocketMessageType.Text) continue;
            try
            {
                using var doc = JsonDocument.Parse(stream.ToArray());
                var root = doc.RootElement;
                if (!root.TryGetProperty("type", out var typeProp)) continue;
                var type = typeProp.GetString();
                if (type == "move" && root.TryGetProperty("x", out var xProp) && root.TryGetProperty("y", out var yProp) &&
                    xProp.TryGetSingle(out var x) && yProp.TryGetSingle(out var y) && float.IsFinite(x) && float.IsFinite(y))
                {
                    player.X = Math.Clamp(x, -100f, 100f);
                    player.Y = Math.Clamp(y, -100f, 100f);
                    await Broadcast(JsonSerializer.Serialize(new { type = "move", id, x = player.X, y = player.Y }), id);
                }
                else if (type == "chat" && root.TryGetProperty("message", out var msgProp))
                {
                    var message = (msgProp.GetString() ?? "").Trim();
                    if (message.Length > 160) message = message[..160];
                    if (message.Length > 0) await Broadcast(JsonSerializer.Serialize(new { type = "chat", id, message }), 0);
                }
                else if (type == "ping") await player.Send("{\"type\":\"pong\"}");
            }
            catch (JsonException) { Console.WriteLine($"Invalid JSON from player {id}"); }
        }
    }
    catch (OperationCanceledException) { }
    catch (WebSocketException ex) { Console.WriteLine(ex.Message); }
    finally
    {
        players.TryRemove(id, out _);
        await Broadcast(JsonSerializer.Serialize(new { type = "leave", id }), id);
    }
});
app.Run();

async Task Broadcast(string json, int exceptId)
{
    var sends = players.Values.Where(p => p.Id != exceptId).Select(async p =>
    {
        try { await p.Send(json); } catch (WebSocketException) { } catch (ObjectDisposedException) { }
    });
    await Task.WhenAll(sends);
}

sealed class Player(int id, WebSocket socket)
{
    private readonly SemaphoreSlim gate = new(1, 1);
    public int Id { get; } = id;
    public float X { get; set; }
    public float Y { get; set; }
    public string Name { get; } = $"Player {id}";
    public async Task Send(string json)
    {
        await gate.WaitAsync();
        try
        {
            if (socket.State == WebSocketState.Open)
                await socket.SendAsync(Encoding.UTF8.GetBytes(json), WebSocketMessageType.Text, true, CancellationToken.None);
        }
        finally { gate.Release(); }
    }
}