# Unity Client MVP

Unity 2022.3 LTS 2D starter client. Networking uses NativeWebSocket.

1. Install Unity 2022.3 LTS with Windows Build Support and Android Build Support as needed.
2. Open this UnityClient folder in Unity Hub.
3. Wait for Package Manager to install NativeWebSocket.
4. Create the first scene following Assets/Scripts/Bootstrap/GameSceneSetup.md.
5. Add GameBootstrap and GameDebugHUD to one empty GameObject.

Run the server from repository root:
```powershell
dotnet run --project Server
```
Default endpoint: ws://127.0.0.1:14445/ws

For Android, set the GameNetworkClient serverUrl to the PC LAN IP, e.g. ws://192.168.1.10:14445/ws. Both devices must share Wi-Fi; allow inbound TCP 14445 in Windows Firewall.

Controls: WASD / arrows to move. The HUD shows connection state and ID and provides a simple chat test.

This is a networking prototype only: no account system, database persistence, map instances, combat, inventory, or anti-cheat yet.