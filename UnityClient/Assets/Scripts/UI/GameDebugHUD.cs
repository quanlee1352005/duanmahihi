using UnityEngine;

public class GameDebugHUD : MonoBehaviour
{
    private GameNetworkClient network;
    private string chat = "";
    private void Start() { network = FindObjectOfType<GameNetworkClient>(); }

    private void OnGUI()
    {
        if (network == null) network = FindObjectOfType<GameNetworkClient>();
        if (network == null) return;
        GUI.Box(new Rect(12, 12, 310, 112), "DUANMAHIHI - NETWORK TEST");
        GUI.Label(new Rect(24, 42, 285, 22), "Status: " + network.ConnectionStatus);
        GUI.Label(new Rect(24, 65, 285, 22), "Player ID: " + network.PlayerId);
        GUI.Label(new Rect(24, 88, 285, 22), "Move with WASD / Arrow keys");
        GUI.Box(new Rect(12, 134, 310, 78), "Chat test");
        chat = GUI.TextField(new Rect(24, 162, 190, 28), chat, 160);
        if (GUI.Button(new Rect(220, 162, 88, 28), "Send"))
        {
            network.SendChat(chat);
            chat = "";
        }
    }
}