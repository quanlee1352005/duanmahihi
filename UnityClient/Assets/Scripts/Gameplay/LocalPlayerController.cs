using UnityEngine;

public class LocalPlayerController : MonoBehaviour
{
    [SerializeField] private float moveSpeed = 4f;
    [SerializeField] private float worldLimit = 9f;
    [SerializeField] private float sendInterval = 0.1f;
    private GameNetworkClient networkClient;
    private float sendTimer;

    public void Initialize(GameNetworkClient client) { networkClient = client; }

    private void Update()
    {
        var direction = new Vector2(Input.GetAxisRaw("Horizontal"), Input.GetAxisRaw("Vertical")).normalized;
        transform.position += (Vector3)(direction * moveSpeed * Time.deltaTime);
        var p = transform.position;
        p.x = Mathf.Clamp(p.x, -worldLimit, worldLimit);
        p.y = Mathf.Clamp(p.y, -worldLimit, worldLimit);
        transform.position = p;
        sendTimer += Time.deltaTime;
        if (sendTimer >= sendInterval)
        {
            sendTimer = 0;
            networkClient?.SendPosition(new Vector2(p.x, p.y));
        }
    }
}