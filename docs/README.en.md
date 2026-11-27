# LxGameQA and inherited documentation

[简体中文](README.md) | English

Start with the [LxGameQA README](../README.md), [recording guide](LXGAMEQA_RECORDING.md), [build guide](LXGAMEQA_BUILD.md), and [0.1.52 delivery record](LXGAMEQA_RELEASE_0.1.52.md). Jev feedback control is documented in [continuous game control](dev/lxgameqa-realtime-control.md).

The index below is retained from Mika for inherited features. Its About, license, phone-call, WeChat, proactive and application-update entry instructions may not apply to this customization.

## Getting started (in order)

| Doc | What it covers | When to read it |
| --- | --- | --- |
| [Models and sign-in](models.en.md) | Adding a model provider, signing in with an account, reasoning effort, models on your own computer or LAN | First thing after installing |
| [Setting up phone control](setup-guide.en.md) | Pairing wireless debugging, accessibility, starting from a computer over USB, step by step | When you want Mika to operate phone apps; skip it if you only chat, browse and work with files |
| [Ask and Autonomous](modes.en.md) | Which steps Mika asks you about first in each mode | Before you hand it real work |

## Using it

| Doc | What it covers |
| --- | --- |
| [Features in detail](features.en.md) | The details behind each item under "What it can do" in the README: background screen, browser, the screen you're looking at, schedules, interrupting, memory, sandbox and more |
| [FAQ](faq.en.md) | Questions about installing, phone control, models, computers, language and privacy |
| [Disclaimer, data and privacy](disclaimer.en.md) | Beta notes, risks of use, where your data is stored and where it goes |

## Using it from a computer

Start with [Use Mika from a computer](computer.en.md): pick CLI + Skill or MCP, and USB or Wi-Fi / VPN. Then follow the matching doc below.

| Doc | What it covers |
| --- | --- |
| [CLI / Skill: install, update and remove](computer-install.en.md) | Installing the `mika` command or the Skill for your agent |
| [CLI and Skill: connection and task commands](cli.en.md) | Commands to connect to the phone, submit tasks, check progress, answer questions and add instructions |
| [Feishu bot](feishu.en.md) | QR creation, linking an existing app, private-message tasks and results |
| [Computer access (MCP)](mcp.en.md) | Letting an MCP client hand tasks to Mika: USB, Wi-Fi / VPN, tools, security |
| [Install with an AI agent on your computer](install-with-agent.en.md) | Installation steps written for an AI agent on your computer: with the phone on USB, hand it this doc and it sets things up for you |

## Developing Mika

To contribute code or add usage knowledge for apps and websites, read the [contributing guide](../.github/CONTRIBUTING.md) first, then the [developer docs](dev/README.en.md) (architecture, knowledge format, roadmap and more).
