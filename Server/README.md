# Game WebSocket Server

.NET 8 ASP.NET Core WebSocket server for the Unity MVP.

## Run
From the repository root:
```powershell
dotnet run --project Server
```
HTTP listens on port 14445.
- Health: http://localhost:14445/health
- WebSocket: ws://localhost:14445/ws

For Android on the same Wi-Fi, replace 127.0.0.1 in Unity with the PC's LAN IPv4 address and allow inbound TCP 14445 in Windows Firewall.

## JSON protocol
Client messages:
```json
{"type":"move","x":2.5,"y":-1.0}
{"type":"chat","message":"Hello!"}
{"type":"ping"}
```
Server messages: welcome (ID and player snapshot), spawn, move, leave, chat, pong.

This is an MVP relay only. It has no accounts, authentication, database persistence, map instances, authoritative combat, rate limiting or TLS. Do not expose it publicly before adding these protections.