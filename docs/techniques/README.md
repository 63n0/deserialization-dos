---
title: Techniques
weight: 10
---

Each technique is described once, independently of any runtime. Its page states what it requires and, for each runtime and serializer, whether it works there and why or why not.

- [SerialDOS](serialdos/README.md): nested collections whose hash code computation grows exponentially with their depth (CPU).
- [Pufferfish](pufferfish/README.md): nested collections whose string conversion grows exponentially with their depth and holds the result in memory (memory and CPU).
- [Turtles all the way down](turtles/README.md): a collection that contains itself, whose hash code computation recurses until it reaches the limit of the stack (stack).
