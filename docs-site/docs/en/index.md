---
layout: home
title: AiMax - AI Coding Tool & Linux Terminal on Android
titleTemplate: false
description: AiMax is an open-source AI coding tool for Android that needs no computer. It ships a built-in Linux container and terminal so the AI Agent can read/write code and run builds on its own, with Git version control, the MCP protocol and remote SSH support.
head:
  - - meta
    - name: keywords
      content: AiMax, Android AI coding, mobile development, Linux terminal, PRoot, Termux, AI Agent, MCP, code editor, Git client, mobile workstation, remote SSH

hero:
  name: AiMax
  text: AI Coding Tool & Mobile Workstation on Your Phone
  tagline: No computer needed — write, debug and commit entirely from your phone. A built-in Linux container and terminal let the AI Agent read/write files, run shell commands and execute builds on its own, with Git, MCP, remote SSH and a full model ecosystem.
  image:
    src: /logo.png
    alt: AiMax
  actions:
    - theme: brand
      text: Quick Start
      link: /en/guide/quick-start
    - theme: alt
      text: Download APK
      link: https://github.com/steveneng2020/AiMax/releases/latest
    - theme: alt
      text: GitHub
      link: https://github.com/steveneng2020/AiMax

features:
  - title: AI Agent
    details: Supports OpenAI / Anthropic / Gemini compatible protocols, with multiple vendors switchable anytime. Built-in tools cover file read/write, shell execution, background terminal, web search and image recognition, with streaming output and automatic context compression for long conversations.
  - title: Built-in Terminal & Linux Container
    details: A local container built on Termux components and PRoot, shipping with an Alpine image. Import custom rootfs, mount host directories, and keep terminals running in the background.
  - title: Remote SSH Mode
    details: Use a remote server as the execution backend — commands over the exec channel, files over SFTP, terminals over the shell channel. Operate remote projects directly from your phone.
  - title: Checkpoints & Undo
    details: File snapshots are recorded automatically before the AI modifies code, so you can roll back with one tap in the conversation — restore code only, conversation only, or both.
  - title: MCP, Skills & Memory
    details: Connect local stdio and remote HTTP MCP servers to dynamically extend tools. Global and project-level skills plus long-term memory let the AI reuse experience across sessions.
  - title: Git & Workspace Sync
    details: Built-in status, branch, commit, diff and tag management. SFTP / FTP sync support, plus a built-in FTP server for managing files from your computer.
---

::: info About this project
AiMax is a fork of [Nox](https://github.com/xzyy03/Nox), which in turn is based on [jieapi/aicode](https://github.com/jieapi/aicode). AiMax keeps the fork relationship with Nox so upstream updates can be merged continuously. The package name is `com.aimax`, which coexists with Nox's `com.nox`. Contact: steveneng@163.com.
:::
