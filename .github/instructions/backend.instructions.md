---
applyTo: "src/main/**,src/test/**,pom.xml"
---

# Java and Spring Boot

Follow the server rules in AGENTS.md. Maintain the controller/service/repository/DTO boundaries and preserve existing API contracts. Check authorization against the authenticated principal for every file operation. Use isolated test storage, BCrypt password hashing, validated JWT claims and parameterized JPA operations. Never use destructive schema initialization with persisted metadata. Verify changes with Maven and targeted regression tests.
