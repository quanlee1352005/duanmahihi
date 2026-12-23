using System.Collections.Generic;
using UnityEngine;

public class RemotePlayersView : MonoBehaviour
{
    private readonly Dictionary<int, Transform> remotePlayers = new();

    public void HandleMessage(NetworkMessage m)
    {
        switch (m.type)
        {
            case "welcome":
                if (m.players != null)
                    foreach (var p in m.players) CreateOrMove(p.id, p.x, p.y, p.name);
                break;
            case "spawn":
            case "move":
                if (m.id > 0) CreateOrMove(m.id, m.x, m.y, m.name);
                break;
            case "leave":
                Remove(m.id);
                break;
        }
    }

    private void CreateOrMove(int id, float x, float y, string playerName)
    {
        if (!remotePlayers.TryGetValue(id, out var player))
        {
            var obj = new GameObject("Remote Player " + id);
            var sr = obj.AddComponent<SpriteRenderer>();
            sr.sprite = RuntimeSpriteFactory.Circle(new Color(1f, 0.55f, 0.2f));
            obj.transform.localScale = Vector3.one * 0.8f;
            var labelObj = new GameObject("Name");
            labelObj.transform.SetParent(obj.transform, false);
            labelObj.transform.localPosition = new Vector3(0, 0.65f, 0);
            var label = labelObj.AddComponent<TextMesh>();
            label.text = string.IsNullOrWhiteSpace(playerName) ? "Player " + id : playerName;
            label.characterSize = 0.12f;
            label.fontSize = 48;
            label.anchor = TextAnchor.MiddleCenter;
            label.color = Color.white;
            player = obj.transform;
            remotePlayers.Add(id, player);
        }
        player.position = new Vector3(x, y, 0);
    }

    private void Remove(int id)
    {
        if (!remotePlayers.TryGetValue(id, out var p)) return;
        Destroy(p.gameObject);
        remotePlayers.Remove(id);
    }
}