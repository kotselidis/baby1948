# Baby1948

In 1948 the Manchester Baby was the first computer that ran a program from its own memory: 32 lines with 32 bits, shown as dots and dashes on a green screen. Here you see one of them at its original speed, in the round screen of the replica in Manchester. Then you zoom out, until there are a million, and all of them really run on the GPU.

## Try it in the browser

There is also a web version, with nothing to install: **[open Baby1948](https://kotselidis.net/baby1948-web/)**. Everything runs on your own computer: the kernels on your graphics card through WebGPU, and the rest of the Java as JavaScript. You need a browser with WebGPU, such as a current Chrome. A few things are different: the narrator has his own voice in the tutorial, but speaks about running programs with a voice of your computer, the page does not say how busy the GPU is, and **Find a program** compares the GPU with plain Java on one core only.

Its code is in [baby1948-web](https://github.com/kotselidis/baby1948-web), converted from this repository with [demo-to-go](https://github.com/kotselidis/demo-to-go). To run the original with Java, see [Start it](#start-it).

![One machine](media/one.jpg)

![1,048,576 machines](media/million.jpg)

## Start it

You need a Mac with Apple silicon. With [JBang](https://www.jbang.dev), without cloning anything:

```bash
jbang baby1948@kotselidis/baby1948
```

Or from a clone, with JDK 25:

```bash
git clone https://github.com/kotselidis/baby1948 && cd baby1948
./run.sh
```

When it is ready, the terminal says so: open http://localhost:8190. JBang fetches JDK 25 if you do not have it, and TornadoVM comes from Maven Central. `./run.sh` also runs the tests on its first start. When the narrator speaks for the first time, 164 MB are downloaded for the voice, only once, to `~/.cache/baby1948`.

To end it, close the page: a few seconds later the server stops too. Ctrl+C in the terminal works as well, and `KEEP=true` keeps the server running without a page. `PORT` changes the port, and `GPU_MEMORY` how much memory the GPU may use at most (4GB).

## What you can do

- **Tutorial** explains the machine in 11 short lessons, from a single bit to the first program of 1948. A narrator reads them to you, and you try each thing yourself. **Voice on** switches him off.
- At the top right you see TornadoVM at work: how busy the GPU is, with all programs on this computer, and how long each kernel takes. **More** shows the rest.
- On the right you see the program of the machine, live while it runs. **Program** stops it, so that you can write your own. Type instructions or numbers into the 32 lines, or click on the dots in the round screen to switch single bits. **Run**, **Step** and **From the start** do what they say, and each step is explained in plain words. There are examples to begin with: an addition, a countdown, a multiplication, and the first program.
- **Zoom out** goes from one machine to all of them. Scroll and drag to go anywhere, and click on a machine to fly to it.
- **LLM on Baby** turns 643,280 of the machines into a very small language model that tells a story. First the demo explains what you are going to see. While the story grows, you see the model's three best guesses for the next piece of a word, and how likely each one is. A small table tells which model it is: stories260K, with about 260,000 weights. The names beside the wall say which machines are which layer of the model. The narrator reads the explanation and the story. Write how the next one begins. Click on any machine to see what it does: it is one weight, a piece of the memory, or it adds up. At the speed of 1948 a word piece takes about 2 seconds.
- **Webcam** turns the wall into a mirror: each machine is one point of the picture, and switches on more of its free bits where it is bright. The narrator explains it. The pictures stay on your computer and are not saved.
- **Speed**: as the narrator speaks, one instruction after the other, while he says what each one does; one instruction a second; as in 1948; or as fast as the GPU can.
- **Number** gives the machine in the middle a new number. It looks for its highest factor.
- **Find a program**: say a number, and the GPU tries random programs until one gives it. The CPU does the same, with plain Java and with the Vector API. Then you can watch the program that was found.

![A lesson, with the program on the right](media/program.jpg)

![The machines are a language model and tell a story; the bands are its five layers](media/story.jpg)

![The Mona Lisa in front of the webcam](media/webcam.jpg)

## How it works

1. The program is the one of 21 June 1948, as Tom Kilburn and Geoff Tootill reconstructed it in 1996. It finds the highest factor of a number, only by subtraction.
2. An exact simulator in plain Java gives the answers from 1948 and takes as many instructions as Tootill published. For one number, 262,144, his article has 2,097,147 where the simulator counts 2,097,157; his other figures only fit the second.
3. TornadoVM runs 1,048,576 machines at once. A test compares their memory with the simulator, bit for bit, also for random programs.
4. The program leaves 632 of the 1,024 bits free. The big picture is in these bits: the wall shows the memory of the machine in the middle, live, or your webcam. The answers stay right.
5. TornadoVM draws the wall as well: 9 kernels for each picture, with the running machines, and all of them use the `KernelContext`. Its profiler measures them every few seconds. The browser only adds the green.
6. Your own program runs on the GPU too, on the machine in the middle. A test runs all examples in the simulator and compares the answers with what the lessons say.
7. The Baby cannot multiply, so each of the 260,000 weights of the language model becomes a program of its own, with 29 instructions at most. Other Babies add up what those have found, 15 numbers each. What the model remembers of the story becomes programs too. A test compares every sum with plain Java. They could not have worked together in 1948: here the GPU carries the numbers from one to the next, and that is not counted in their speed. Java does the roots, the exponentials and about 5 of 100 multiplications.
8. The narrator is a synthetic voice: Kokoro, a speech network with 82 million parameters, in jinfer on the CPU. The man is British; [sounds.py](scripts/sounds.py) gives his dictionary vowels of the north of England. It is not the voice of a real person from Manchester. Everything stays on your computer.

## How fast it is

On a Mac with an M4 Pro:

- 60 pictures a second with 2560 x 1456 pixels, also while zooming and with the webcam, in Chrome.
- About 17 billion instructions a second when it only computes. One Baby did about 830.
- The story: over 70 word pieces a second when nothing is drawn.
- Finding a program: about 400 million programs a second on the GPU, 100 million with plain Java on all cores of the CPU, 20 to 30 million with the Vector API. The vectors of this CPU hold only four numbers, and each program reads somewhere else.

`./mvnw test -Dmeasure=true` measures the speed again.

## What it cannot do

- The language model only knows short stories for children. It cannot answer questions, and often its stories make little sense.
- Large numbers are hard to find: up to about 60 it takes a moment, for 1,000 there was nothing among 6.7 billion programs.
- While you program, all machines stop and start together.
- Your program is gone when you reload the page.
- While the GPU looks for a program, the wall stands still.

## Thanks to

Freddie Williams, Tom Kilburn and Geoff Tootill, who built it. The voice is [Kokoro](https://huggingface.co/hexgrad/Kokoro-82M), and its dictionary comes from [Misaki](https://github.com/hexgrad/misaki), both Apache 2.0. The language model is [stories260K](https://huggingface.co/karpathy/tinyllamas) by Andrej Karpathy, MIT licence.

- Geoff Tootill, [The Original Original Program](https://www.computerconservationsociety.org/resurrection/res20.htm), Resurrection 20, 1998
- Chris Burton, [Programmer's Reference Manual](https://www.curation.cs.manchester.ac.uk/computer50/www.computer50.org/mark1/prog98/ssemref.html), 1997
- University of Manchester, [The Baby](https://www.curation.cs.manchester.ac.uk/computer50/www.computer50.org/mark1/new.baby.html) and [The First Program](https://www.curation.cs.manchester.ac.uk/computer50/www.computer50.org/mark1/firstprog.html)
- University of Edinburgh, [HASE model of the Baby](https://homepages.inf.ed.ac.uk/rni/hase/models/mu_baby/index.html)
- The photos of the replica in the Science and Industry Museum in Manchester, shown darker: the round screen is [SSEM Manchester museum close up](https://commons.wikimedia.org/wiki/File:SSEM_Manchester_museum_close_up.jpg) by Parrot of Doom, [CC BY-SA 3.0](https://creativecommons.org/licenses/by-sa/3.0/), and all of it is [Manchester baby head on](https://commons.wikimedia.org/wiki/File:Manchester_baby_head_on.JPG) by Geni, [CC BY-SA 4.0](https://creativecommons.org/licenses/by-sa/4.0/), made smaller. The licences also hold for the pictures above.
