# HLEWind

HLEWind runs 16-bit Windows 3.x programs on Android by **high level emulation**:
it does not install Windows. A small 16-bit x86 interpreter runs the program's
own code, and every Windows API call the program makes is handled by a host
function that acts on a virtual screen and a virtual window.

The first supported program is Microsoft Reversi (`REVERSI.EXE`, Windows 3.x):
<https://archive.org/details/REVERSI_201612>

## Layout

```
core/     portable C99 emulator, no dependencies
  ne.c        NE (New Executable) loader, fixups, import thunks
  cpu.c       16-bit x86 interpreter
  win16.c     KERNEL/USER/GDI API implemented on the host
  ui.c        window manager, chrome, input queue, dialogs
  gdi.c       software rasteriser (rects, lines, text, bitmaps)
  machine.c   run loop, host->guest calls, API dispatch
android/  Android app (Java + JNI + CMake)
tools/    hostrun.c: desktop runner that saves PNG frames
```

## Build the core and run a program on a desktop

```sh
gcc -std=c99 -O2 -Wall -I core -o hostrun tools/hostrun.c core/*.c
HLEW_TRACE=1 ./hostrun REVERSI.EXE frame.png "steps=400000"
```

The runner accepts `steps=N`, `click=x,y`, `move=x,y` and `save=path` tokens.

## Build the Android app

```sh
./android/build.sh     # -> android/HLEWind-debug.apk
```

`build.sh` needs a JDK 17 and an Android SDK with NDK under `tools/`; it links
`core/*.c` through JNI and falls back to a stub core if the core does not
compile.

## How it works

* Imports are resolved by ordinal, using the ordinal to name tables of the
  Windows 3.x DLLs.
* Every import call site is patched to a thunk at `CS = 0x00F0`, `IP = import
  index`. The interpreter stops there and the host runs the API function, then
  emulates the `retf n` of the PASCAL calling convention.
* Host to guest calls (window procedures, dialog procedures) push the arguments
  and a return address at `0x00F1:0xFFF0`.
* Blocking APIs (`GetMessage`, `MessageBox`, `DialogBox`) return 0 from the
  handler; the interpreter leaves `CS:IP` at the thunk so the call is retried
  when input arrives.

## Status

Reversi loads, registers its window class, creates its window, runs its
message loop and draws its board and pieces. The client area still ends up
blank in the saved frame: a later paint pass erases it, and the program's
pattern brush handle is corrupted by a stack imbalance in its `WM_CREATE`
path. The menu bar is not implemented yet.

Microsoft Reversi is Microsoft's software; it is not part of this repository.
