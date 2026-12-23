using System;
using System.Text;
using NativeWebSocket;
using UnityEngine;

public class GameNetworkClient : MonoBehaviour
{
    [SerializeField] private string serverUrl = "ws://127.0.0.1:14445/ws";
    private WebSocket socket;
    public int PlayerId { get; private set; } = -1;
    public string ConnectionStatus { get; private set; } = "Disconnected";
    public event Action<NetworkMessage> MessageReceived;

    public async void ConnectToServer()
    {
        if (socket != null && socket.State == WebSocketState.Open) return;
        ConnectionStatus = "Connecting...";
        socket = new WebSocket(serverUrl);
        socket.OnOpen += () => ConnectionStatus = "Connected";
        socket.OnError += error => { ConnectionStatus = "Error: " + error; Debug.LogError(error); };
        socket.OnClose += code => ConnectionStatus = "Disconnected (" + code + ")";
        socket.OnMessage += bytes =>
        {
            var message = JsonUtility.FromJson<NetworkMessage>(Encoding.UTF8.GetString(bytes));
            if (message == null) return;
            if (message.type == "welcome") PlayerId = message.id;
            MessageReceived?.Invoke(message);
        };
        try { await socket.Connect(); }
        catch (Exception ex) { ConnectionStatus = "Connection failed"; Debug.LogException(ex); }
    }

    public async void SendPosition(Vector2 p)
    {
        if (socket == null || socket.State != WebSocketState.Open) return;
        await socket.SendText(JsonUtility.ToJson(new MoveMessage { type = "move", x = p.x, y = p.y }));
    }

    public async void SendChat(string text)
    {
        if (socket == null || socket.State != WebSocketState.Open || string.IsNullOrWhiteSpace(text)) return;
        await socket.SendText(JsonUtility.ToJson(new ChatMessage { type = "chat", message = text.Trim() }));
    }

    private void Update()
    {
#if !UNITY_WEBGL || UNITY_EDITOR
        socket?.DispatchMessageQueue();
#endif
    }

    private async void OnApplicationQuit()
    {
        if (socket != null) await socket.Close();
    }

    [Serializable] private class MoveMessage { public string type; public float x; public float y; }
    [Serializable] private class ChatMessage { public string type; public string message; }
}

[Serializable]
public class NetworkMessage
{
    public string type;
    public int id;
    public float x;
    public float y;
    public string name;
    public string message;
    public PlayerSnapshot[] players;
}

[Serializable]
public class PlayerSnapshot
{
    public int id;
    public float x;
    public float y;
    public string name;
}