# Chat Application

[![CI](https://github.com/kentakaa/Chat-application/actions/workflows/ci.yml/badge.svg)](https://github.com/kentakaa/Chat-application/actions/workflows/ci.yml)

A privacy-first, real-time messaging backend built with Spring Boot, Native WebSocket, and MongoDB. The project focuses on secure, low-overhead message delivery with an opt-in connection model rather than open broadcast messaging.

> Status: Under active development. Core messaging and authentication flows are functional and hardened; some features listed below are still being implemented. Not production-ready yet.

## Overview

Most tutorial-style chat apps rely on STOMP over WebSocket and broadcast messages to every connected client. This project takes a different approach: it uses Native WebSockets directly, routes messages only to the intended recipients, and treats direct messaging as an explicit, consent-based interaction rather than an always-open channel.

## Features

- Real-time one-on-one and group messaging over Native WebSocket
- Opt-in direct messaging with an explicit connection request flow (Pending, Accepted, Rejected, Closed states) instead of unrestricted messaging
- Session-bound authentication: WebSocket connections are tied to the authenticated HTTP session at handshake time, preventing sender spoofing
- Membership-checked message delivery: every message and typing event is validated against room membership before routing, so non-members cannot inject messages into a room
- Token-bucket rate limiting on message sends and room actions
- Heartbeat-based connection health: clients ping every 30s, dead/half-open sessions are closed after 120s idle and cleaned from the registry
- Thread-safe, in-memory connection registry with per-session send serialization, so concurrent sends to one session cannot corrupt frames or block a room
- Room snapshot cache (status, initiator, members) so the hot message path needs zero database reads once warm
- Event-driven background processing so message handling does not block HTTP request threads
- MongoDB schema supporting direct messages and group chats through a single, unified collection, with unique room-name index, members index, and a compound room+timestamp index for history queries
- Duplicate-safe DM creation: concurrent requests for the same DM return the existing room instead of creating duplicates
- Load tested with k6 at 500 virtual users
- Distraction-free, minimal UI

## Monitoring & Observability

The application includes a monitoring stack using **Spring Boot Actuator, Micrometer, Prometheus, and Grafana**.

```text
Spring Boot Application
        │
        ├── Actuator
        │
        └── Micrometer
                │
                ▼
      /actuator/prometheus
                │
                ▼
           Prometheus
                │
                ▼
             Grafana
```

## Tech Stack

- Backend: Java 21, Spring Boot, Spring Security, Spring MVC
- Real-time layer: Native WebSocket
- Database: MongoDB
- Build tool: Maven
- Frontend: Thymeleaf + vanilla JavaScript
- CI: GitHub Actions (tests + JS syntax check on every push)

## Architecture Notes

- WebSocket handshake authentication is bound to the existing HTTP session (JSESSIONID) rather than trusting client-supplied identity fields, closing a common spoofing gap in naive WebSocket implementations.
- Every inbound frame passes one validation pipeline — strict sender match, allowed type, rate limit, room membership and status checks — including typing indicators, which naive implementations often leave unchecked.
- Active connections are tracked in a thread-safe map keyed by user identity, so messages are routed directly to the relevant session(s) instead of being broadcast to every open connection.
- Business logic lives in the service layer; controllers only map requests and responses. Leave/delete flows enforce membership before any state change.
- Non-critical background work is dispatched through Spring's application event system, keeping the main request/response cycle fast.

## Testing

108 automated tests (JUnit + Mockito) covering the WebSocket validation pipeline, room lifecycle, rate limiting, and controllers. CI runs the full suite plus a JavaScript syntax check on every push.

```bash
./mvnw test
```

## Current Limitations / Work in Progress

- Single-instance only: sessions and caches are in-memory, so horizontal scaling needs a shared pub/sub layer (planned: Redis)
- No client reconnect yet: a dropped connection needs a manual refresh (heartbeat detects dead connections; reconnect is next)
- Read receipts, unread counts, and push notifications are not implemented yet
- Group moderation rules are still being expanded
- API documentation is not yet published

## Running Locally

1. Clone the repository
2. Configure MongoDB connection details in `application.properties`
3. Build the project with Maven: `./mvnw clean install`
4. Run the application: `./mvnw spring-boot:run`

## Roadmap

- Client reconnect with backoff
- Read receipts and unread counts
- Redis-backed presence/pub-sub for multi-instance deployment
- API documentation (OpenAPI)

## License

Not yet decided.
