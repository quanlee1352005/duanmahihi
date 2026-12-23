using UnityEngine;

public class GameBootstrap : MonoBehaviour
{
    private void Start()
    {
        Application.targetFrameRate = 60;
        var cameraObj = Camera.main != null ? Camera.main.gameObject : new GameObject("Main Camera");
        cameraObj.tag = "MainCamera";
        cameraObj.transform.position = new Vector3(0, 0, -10);
        var cam = cameraObj.GetComponent<Camera>();
        if (cam == null) cam = cameraObj.AddComponent<Camera>();
        cam.orthographic = true;
        cam.orthographicSize = 6;
        cam.backgroundColor = new Color(.08f, .1f, .14f);

        var arena = new GameObject("Arena");
        var ground = arena.AddComponent<SpriteRenderer>();
        ground.sprite = RuntimeSpriteFactory.Square(new Color(.16f, .22f, .2f));
        arena.transform.localScale = new Vector3(20, 12, 1);
        ground.sortingOrder = -10;

        var network = gameObject.AddComponent<GameNetworkClient>();
        var remoteView = gameObject.AddComponent<RemotePlayersView>();
        network.MessageReceived += remoteView.HandleMessage;

        var local = new GameObject("Local Player");
        local.AddComponent<SpriteRenderer>().sprite = RuntimeSpriteFactory.Circle(new Color(.2f, .75f, 1f));
        local.transform.localScale = Vector3.one * .9f;
        local.AddComponent<LocalPlayerController>().Initialize(network);
        network.ConnectToServer();
    }
}