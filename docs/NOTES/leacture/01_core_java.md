# Core Java

- **Video:** [starts at 00:00:00](https://www.youtube.com/watch?v=q6z_UCBM5Ek)
- **Source code:** [navinreddy20/Javacode](https://github.com/navinreddy20/Javacode)

## 1. Installing the JDK and VS Code

**JDK (Java Development Kit)** is the toolkit for writing, compiling and running Java programs.

1. Download the JDK from [Oracle](https://www.oracle.com/java/technologies/downloads/) or [Adoptium](https://adoptium.net/) and install it. Prefer an LTS (Long-Term Support) version: 17, 21 or 25.
2. Check it in a **new** terminal:

   ```powershell
   java -version
   javac -version
   ```

3. Install [VS Code](https://code.visualstudio.com/), then add the **Extension Pack for Java** from the Extensions tab.

**PATH** is the list of folders the terminal searches for commands. If `java` is "not recognized", either the JDK is not on PATH or the terminal was opened before it was added.

### JDK vs JRE vs JVM

| Name | Contains | Purpose |
|---|---|---|
| **JVM** (Java Virtual Machine) | The engine that runs bytecode | Runs the program |
| **JRE** (Java Runtime Environment) | JVM + standard libraries | Everything needed to *run* Java |
| **JDK** (Java Development Kit) | JRE + tools such as `javac` and `jshell` | Everything needed to *develop* Java |

So: **JDK ⊃ JRE ⊃ JVM**

## 2. JShell

JShell is an interactive tool for trying Java one line at a time, without a class, a `main` method or a separate compile step. It was added in Java 9.

```text
> jshell
jshell> int a = 5
a ==> 5

jshell> a + 3
$2 ==> 8

jshell> System.out.println("Hi")
Hi

jshell> /exit
```

`$2` is a variable JShell creates to hold a result you did not name.

JShell is good for quick experiments. Real programs go in `.java` files.

## 3. Hello World

Create `Hello.java`:

```java
public class Hello {
    public static void main(String[] args) {
        System.out.println("Hello World");
    }
}
```

Compile and run:

```powershell
javac Hello.java    # creates Hello.class
java Hello          # prints Hello World (no .class here)
```

**The file name must match the public class name**, including capital letters: `public class Hello` goes in `Hello.java`.

### What each word means

| Part | Meaning |
|---|---|
| `public` | Accessible from anywhere, so the JVM can call it |
| `class Hello` | Defines a class; Java code lives inside classes |
| `static` | Belongs to the class, so the JVM can call it without creating an object |
| `void` | The method returns nothing |
| `main` | The name the JVM looks for; execution starts here |
| `String[] args` | Receives command-line arguments |
| `System.out.println()` | Prints text and moves to a new line |

`String a[]` and `String[] args` mean the same thing. The variable name can be anything.

> **Java 25:** the short form `void main() { IO.println("Hello World"); }` also works. Learn the full form first, because most existing code and Spring Boot projects use it.

## 4. Compiler (`javac`)

The compiler translates Java source code (`.java`) into bytecode (`.class`).

It also checks the code before it runs. A missing semicolon or a wrong type gives a **compile-time error**, and no `.class` file is created for that code. Problems that appear while the program is running, such as dividing an integer by zero, are **runtime errors**.

## 5. Bytecode

Bytecode is the compiler's output, stored in `.class` files. It sits between the two languages involved:

- Humans write Java code.
- The **JVM** understands bytecode.
- The **CPU** understands only machine code.

View the bytecode of a class with `javap -c Hello`. The `main` method above becomes:

```text
0: getstatic      // get System.out
3: ldc            // load "Hello World"
5: invokevirtual  // call println
8: return
```

## 6. JVM, OS and Hardware

```text
You → Hello.java → javac → Hello.class (bytecode)
                                 │
                                 ▼
                        ┌─────────────────┐
                        │       JVM       │  finds and runs main()
                        ├─────────────────┤
                        │ OS (Windows...) │
                        ├─────────────────┤
                        │  Hardware (CPU) │
                        └─────────────────┘
```

- **Hardware** is the physical machine: CPU, memory, disk.
- The **OS** runs on the hardware and manages it.
- The **JVM** is a program that runs on the OS.
- **Your Java program** runs inside the JVM.

When you run `java Hello`, the JVM:

1. Loads `Hello.class`.
2. Verifies that the bytecode is safe and valid.
3. Finds `main` and starts executing.
4. Interprets the bytecode, and compiles frequently used parts into machine code for speed. This is the **JIT (Just-In-Time) compiler**.

The JVM also frees memory that is no longer used (**garbage collection**).

**Two compilers:** `javac` turns source code into bytecode *before* running. JIT turns bytecode into machine code *while* running.

## 7. Platform Independence

A **platform** is the combination of OS and hardware, such as Windows on an Intel CPU.

A C program is normally compiled to machine code for one platform, so it must be compiled again for another. Java compiles to bytecode, and the same `.class` file runs on any platform that has a compatible JVM.

```text
                    ┌→ JVM for Windows → runs on Windows
Hello.class ────────┼→ JVM for Linux   → runs on Linux
                    └→ JVM for macOS   → runs on macOS
```

This is called **WORA: Write Once, Run Anywhere**.

**Java is platform independent, but the JVM is platform dependent.** Each OS needs its own JVM, which is why the JDK has separate downloads for Windows, Linux and macOS.

The JVM must also be new enough: code compiled for Java 25 will not run on a Java 17 JVM.

## 8. `.java`, `.class` and Runtime

| | `.java` | `.class` |
|---|---|---|
| Contains | Source code | Bytecode |
| Written by | You | `javac` |
| Read by | Humans and the compiler | The JVM |

```text
Hello.java ──javac──→ Hello.class ──java──→ Output
           COMPILE TIME            RUNTIME
```

- **Compile time** is when `javac` checks and translates your code.
- **Runtime** is when the JVM is running your program.

`javac` creates one `.class` file **per class**, not per `.java` file. If one file has classes `A` and `B`, you get `A.class` and `B.class`.

### Where the JVM, JRE and JDK fit

```text
┌─ JDK ─────────────────────────────────┐
│  javac, jshell, javap...              │
│  ┌─ JRE ───────────────────────────┐  │
│  │  Libraries (String, System...)  │  │
│  │  ┌─ JVM ─────────────────────┐  │  │
│  │  │  Runs bytecode            │  │  │
│  │  └───────────────────────────┘  │  │
│  └─────────────────────────────────┘  │
└───────────────────────────────────────┘
```

The **libraries (lib)** are ready-made classes that come with Java. You never wrote `System` or `String`; they come from here. The JVM needs them to run your program, so JRE = JVM + libraries.

## 9. `print()` vs `println()`

| Method | After printing |
|---|---|
| `System.out.print()` | Stays on the same line |
| `System.out.println()` | Moves to a new line (`ln` = line) |

```java
System.out.print("A");
System.out.print("B");
System.out.println("C");
System.out.println("D");
```

```text
ABC
D
```

`System` is a class, `out` is the output stream inside it (the console), and `println` is the method that prints. `System` needs a capital `S`.

## 10. Why We Need Variables

Software solves real-world problems in the virtual world. A shopping app, for example, replaces a trip to the shop. To do that, it takes **data** from the user and **processes** it.

- A **database** stores data permanently.
- A **variable** holds data temporarily in memory while the program processes it.

A **variable** is a named box that holds a value:

```text
 int            double          String
┌─────┐        ┌───────┐       ┌─────────┐
│  5  │        │  6.5  │       │ "Navin" │
└─────┘        └───────┘       └─────────┘
  num            marks            user
```

```java
int num = 5;
double marks = 6.5;
String user = "Navin";
```

```text
int    num    =    5    ;
type   name        value
```

The value can change later, but the type cannot:

```java
num = 10;       // allowed
num = "hello";  // error: num is an int
```

## 11. Java Is Strongly Typed

Every variable has a type, and Java only lets you store compatible values in it. The compiler reports a mismatch before the program runs:

```java
int num = "hello";  // error: String cannot be converted to int
int n = 6.5;        // error: possible lossy conversion from double to int
```

Having to fix types at compile time is also called **static typing**. Java is both statically and strongly typed.

## 12. Data Types

```text
Data types
├── Primitive (8)
│   ├── Integer:   byte, short, int, long
│   ├── Decimal:   float, double
│   ├── Character: char
│   └── Boolean:   boolean
└── Non-primitive (reference)
    └── String, arrays, classes, interfaces...
```

### Primitive types

| Type | Size | Range | Example |
|---|---|---|---|
| `byte` | 1 byte | -128 to 127 | `byte b = 127;` |
| `short` | 2 bytes | -32,768 to 32,767 | `short s = 1000;` |
| `int` | 4 bytes | about ±2.1 billion | `int num = 5;` |
| `long` | 8 bytes | about ±9.2 × 10¹⁸ | `long p = 8000000000L;` |
| `float` | 4 bytes | about 6–7 digits of precision | `float f = 99.5f;` |
| `double` | 8 bytes | about 15 digits of precision | `double d = 6.5;` |
| `char` | 2 bytes | 0 to 65,535 | `char c = 'A';` |
| `boolean` | Depends on the JVM | `true` or `false` | `boolean ok = true;` |

1 byte = 8 bits. A `byte` can hold 2⁸ = 256 different values, which gives -128 to 127.

**Defaults to remember:**

- A whole number is an `int`. Add `L` for a `long` value that is too big for `int`.
- A decimal number is a `double`. Add `f` for `float`.

```java
long p = 8000000000;  // error: integer number too large
float f = 6.5;        // error: 6.5 is a double
```

**Which to use:** normally `int` for whole numbers, `double` for decimals, and `long` for very large numbers.

### Primitive vs non-primitive

| | Primitive | Non-primitive |
|---|---|---|
| Variable holds | The value itself | A reference to an object |
| Examples | `int`, `char`, `boolean` | `String`, arrays, your own classes |
| Can be `null` | No | Yes |
| Has methods | No | Yes, such as `user.length()` |
| Name starts with | Lowercase | Usually a capital letter |

**`String` is not a primitive.** It is a class, which is why it has a capital `S`.

## 13. `char` and Unicode

A computer stores only numbers, so each character needs a number.

- **ASCII** has 128 characters: English letters, digits and common symbols.
- **Unicode** covers the world's writing systems, including Hindi, Chinese and Arabic, plus emoji. Its first 128 characters are the same as ASCII.

Java uses Unicode, so `char` takes **2 bytes** instead of the 1 byte used in C.

These three lines all store `A`:

```java
char c1 = 'A';
char c2 = 65;        // Unicode number in decimal
char c3 = 'A';  // the same number in hexadecimal
```

| Character | Decimal | Unicode |
|---|---|---|
| `0` | 48 | `0` |
| `A` | 65 | `A` |
| `a` | 97 | `a` |
| `अ` | 2309 | `अ` |

Because a `char` is a number, you can do arithmetic with it:

```java
char c = 'A';
c++;
System.out.println(c);        // B
System.out.println('A' + 1);  // 66, because the result is an int
System.out.println((int) c);  // 66, the number for B
```

**Quotes matter:** `'A'` is a `char` and `"A"` is a `String`. A `char` holds one character, so `'AB'` is an error.

A single `char` cannot hold most emoji, because their numbers are above 65,535. Java uses two `char` values for them, so store them in a `String`.

## 14. Common Surprises

```java
System.out.println(5 / 2);      // 2, because int / int gives an int
System.out.println(5.0 / 2);    // 2.5
System.out.println(0.1 + 0.2);  // 0.30000000000000004
```

`float` and `double` are approximate, so do not use them for money. Use `BigDecimal` instead.

## 15. Practice Program

Save as `DataTypes.java`, and guess the output before running it:

```java
public class DataTypes {
    public static void main(String[] args) {
        int num = 5;
        double marks = 6.5;
        char grade = 'A';
        boolean passed = true;
        String user = "Navin";

        System.out.print(user + " ");
        System.out.println(marks);
        System.out.println(num / 2);
        System.out.println(grade + 1);
        System.out.println(passed);
    }
}
```

<details>
<summary>Output</summary>

```text
Navin 6.5
2
66
true
```

</details>

## 16. Literals

A **literal** is a fixed value written directly in the code.

```text
int    num    =    5    ;
type   variable    literal
```

`num` can change later. `5` is always `5`.

### Types of literals

| Literal | Examples | Default type |
|---|---|---|
| Integer | `10`, `0b1010`, `8000000000L` | `int` (`long` with `L`) |
| Decimal (floating-point) | `6.5`, `12e3`, `6.5f` | `double` (`float` with `f`) |
| Character | `'A'`, `'\n'`, `'\u0041'` | `char` |
| String | `"Navin"` | `String` |
| Boolean | `true`, `false` | `boolean` |
| Null | `null` | No object; only for non-primitive types |

### Integer literals in different number systems

The same number can be written in four ways. A prefix tells Java which one you are using:

| System | Digits used | Prefix | Writing 10 |
|---|---|---|---|
| Decimal | 0–9 | none | `10` |
| Binary | 0–1 | `0b` | `0b1010` |
| Octal | 0–7 | `0` | `012` |
| Hexadecimal | 0–9, A–F | `0x` | `0xA` |

```java
int binary = 0b1010;
System.out.println(binary);  // 10, because println shows decimal
```

**Be careful with a leading zero:** `012` is octal, so its value is 10, not 12.

### Underscores in numbers

Underscores make large numbers easier to read. Java ignores them:

```java
int crore = 1_00_00_000;
System.out.println(crore);  // 10000000
```

An underscore must be between digits, so `_100` and `100_` do not work as numbers.

### Scientific notation

`e` means "times 10 to the power of". The result is a `double`:

```java
System.out.println(12e3);    // 12000.0  (12 × 10³)
System.out.println(2.5e-3);  // 0.0025   (2.5 × 10⁻³)
```

### Escape sequences

These represent characters that are hard to type directly inside quotes:

| Escape | Meaning |
|---|---|
| `\n` | New line |
| `\t` | Tab |
| `\"` | Double quote |
| `\'` | Single quote |
| `\\` | Backslash |

```java
System.out.println("She said \"Hi\"");  // She said "Hi"
System.out.println("C:\\Users");        // C:\Users
```

### Rules to remember

- `true`, `false` and `null` are lowercase. `True` does not work.
- Java does not treat `1` as `true` or `0` as `false`, unlike C.
- `int x = null;` is an error, because a primitive cannot be `null`.
- `double d = 56;` works and stores `56.0`, because an `int` fits in a `double`.

## 17. Type Conversion and Casting

Sometimes a value of one type has to be stored in a variable of another type. There are two ways this happens:

| | Conversion (implicit / widening) | Casting (explicit / narrowing) |
|---|---|---|
| Direction | Smaller range → larger range | Larger range → smaller range |
| Done by | Java, automatically | You, using `(type)` |
| Data loss | Usually none | Possible |
| Example | `int a = b;` (`b` is a `byte`) | `byte b = (byte) a;` (`a` is an `int`) |

### Conversion (automatic)

```java
byte b = 125;
int a = b;      // byte fits in int
double d = 10;  // stores 10.0
```

Java converts automatically in this direction:

```text
byte → short → int → long → float → double
               ↑
              char
```

`long` (8 bytes) converts to `float` (4 bytes) automatically because `float` has a larger *range*. It has less *precision*, though, so large `int` and `long` values can lose some digits.

### Casting (manual)

```java
int a = 10;
byte b = a;         // error: possible lossy conversion from int to byte
byte c = (byte) a;  // works
```

**Decimal to integer:** the decimal part is removed, not rounded.

```java
int t = (int) 5.6f;  // 5
```

**Value too big for the type:** it wraps around. A `byte` has 256 possible values, so Java keeps the remainder after dividing by 256:

```java
byte k = (byte) 257;  // 1     (257 - 256)
byte m = (byte) 130;  // -126  (130 - 256, because byte stops at 127)
```

**`char` and `int`:**

```java
int n = (int) 'A';   // 65
char c = (char) 98;  // 'b'
```

### What cannot be cast

- `boolean` cannot be converted to or from any other primitive type.
- A `String` cannot be cast to a number. Use a method instead:

```java
int n = (int) "5";              // error
int m = Integer.parseInt("5");  // 5
```

## 18. Type Promotion

In arithmetic, Java automatically **promotes** `byte`, `short` and `char` to `int` before calculating.

```java
byte a = 10;
byte b = 20;
int t = a * b;   // 200
byte r = a * b;  // error: the result is an int
```

This is useful here, because 200 does not fit in a `byte`.

If the operands have different types, the result uses the larger one:

| If either operand is | Result |
|---|---|
| `double` | `double` |
| otherwise `float` | `float` |
| otherwise `long` | `long` |
| otherwise | `int` |

```java
System.out.println(5 / 2);           // 2    (int / int)
System.out.println((double) 5 / 2);  // 2.5  (double / int)
System.out.println((double) (5 / 2)); // 2.0  (divided first, then cast)
```

**Promotion stops at `int`.** Two `int` values give an `int`, even when the result is too big or you store it in a `long`:

```java
long w = 1000000 * 1000000;   // -727379968 (overflowed before being stored)
long x = 1000000L * 1000000;  // 1000000000000
```

## 19. Operators

An **operator** does something with values. The values are called **operands**. In `a + b`, the operator is `+` and the operands are `a` and `b`.

### Arithmetic operators

For `num1 = 7` and `num2 = 5`:

| Operator | Meaning | Example | Result |
|---|---|---|---|
| `+` | Add | `num1 + num2` | 12 |
| `-` | Subtract | `num1 - num2` | 2 |
| `*` | Multiply | `num1 * num2` | 35 |
| `/` | Divide (quotient) | `num1 / num2` | 1 |
| `%` | Modulus (remainder) | `num1 % num2` | 2 |

- `%` is often used to check for even numbers: `n % 2 == 0`.
- With a negative number, `%` takes the sign of the left side: `-7 % 5` is `-2`.
- Dividing an integer by zero throws an `ArithmeticException` at runtime. `7.0 / 0` gives `Infinity`.

### Assignment operators

`=` stores a value. The compound forms calculate and store in one step:

| Short form | Same as |
|---|---|
| `num += 2` | `num = num + 2` |
| `num -= 2` | `num = num - 2` |
| `num *= 2` | `num = num * 2` |
| `num /= 2` | `num = num / 2` |
| `num %= 2` | `num = num % 2` |

There is one difference: compound operators also cast the result for you.

```java
byte c = 10;
c = c + 5;  // error: c + 5 is an int
c += 5;     // works, c is 15
```

## 20. Increment and Decrement

`++` adds 1 and `--` subtracts 1.

| Form | Name | What it does |
|---|---|---|
| `++num` | Pre-increment | Adds 1, **then** gives the value |
| `num++` | Post-increment | Gives the value, **then** adds 1 |
| `--num` | Pre-decrement | Subtracts 1, then gives the value |
| `num--` | Post-decrement | Gives the value, then subtracts 1 |

On its own line, `num++;` and `++num;` have the same effect. The difference matters only when you use the value in the same statement:

```java
int num = 7;
int result = num++;  // result = 7, num = 8

num = 7;
result = ++num;      // result = 8, num = 8
```

**Remember:** look at what comes first. In `++num` the `++` comes first, so it adds first. In `num++` the `num` comes first, so it gives the value first.

**Interview favourites:**

```java
int n = 5;
n = n++;              // n is still 5: the old value is stored back

n = 5;
int z = n++ + ++n;    // 5 + 7 = 12, and n is 7
```

Java evaluates operands from left to right, so these results are always the same. In C and C++, `n++ + ++n` is undefined behaviour. Avoid writing code like this in real programs.

## 21. Relational Operators

Relational operators compare two values. The result is always a `boolean`.

For `x = 6` and `y = 5`:

| Operator | Meaning | Example | Result |
|---|---|---|---|
| `<` | Less than | `x < y` | `false` |
| `>` | Greater than | `x > y` | `true` |
| `<=` | Less than or equal to | `x <= y` | `false` |
| `>=` | Greater than or equal to | `x >= y` | `true` |
| `==` | Equal to | `x == y` | `false` |
| `!=` | Not equal to | `x != y` | `true` |

```java
int x = 6;
int y = 5;
boolean result = x > y;
System.out.println(result);  // true
```

**Easy to get wrong:**

- `=` stores a value and `==` compares. `if (x = 5)` is an error in Java when `x` is an `int`.
- Types are promoted before comparing, so `5 == 5.0` and `'A' == 65` are both `true`.
- Avoid `==` with decimals: `0.1 + 0.2 == 0.3` is `false`.
- Compare the text of `String` values with `.equals()`, not `==`. `==` checks whether both refer to the same object.

## 22. Logical Operators

Logical operators combine `boolean` values.

| Operator | Name | `true` when |
|---|---|---|
| `&&` | AND | Both sides are `true` |
| `\|\|` | OR | At least one side is `true` |
| `!` | NOT | The value is `false` (it reverses the value) |

| A | B | `A && B` | `A \|\| B` |
|---|---|---|---|
| true | true | true | true |
| true | false | false | true |
| false | true | false | true |
| false | false | false | false |

```java
int x = 7, y = 5, a = 5, b = 9;
System.out.println(x > y && a < b);  // true
System.out.println(x > y && a > b);  // false
System.out.println(x > y || a > b);  // true
System.out.println(!(a > b));        // true
```

Java has no `10 < x < 20`. Write `x > 10 && x < 20`.

### Short-circuit

Java skips the right side when the left side already decides the answer:

- `false && ...` is always `false`, so the right side does not run.
- `true || ...` is always `true`, so the right side does not run.

```java
int n = 5;
boolean r = n > 10 && ++n > 0;
System.out.println(n);  // 5, because ++n never ran
```

This is used to avoid errors. Here `name.length()` would crash if `name` were `null`, but it is never reached:

```java
if (name != null && name.length() > 0) { ... }
```

## 23. Bitwise Operators

Bitwise operators work on the individual bits of whole numbers.

For `5` (`0101`) and `3` (`0011`):

| Operator | Name | Rule for each bit | Example | Result |
|---|---|---|---|---|
| `&` | AND | 1 if both are 1 | `5 & 3` | 1 (`0001`) |
| `\|` | OR | 1 if at least one is 1 | `5 \| 3` | 7 (`0111`) |
| `^` | XOR | 1 if they are different | `5 ^ 3` | 6 (`0110`) |
| `~` | NOT | Flips every bit | `~5` | -6 |
| `<<` | Left shift | Moves bits left | `5 << 1` | 10 |
| `>>` | Right shift | Moves bits right, keeps the sign | `-8 >> 1` | -4 |
| `>>>` | Unsigned right shift | Moves bits right, fills with 0 | `-8 >>> 28` | 15 |

- `~n` equals `-n - 1`.
- `n << 1` multiplies by 2, unless it overflows.
- `(n & 1) == 0` checks whether `n` is even.

**`&&` vs `&`:** `&` and `|` also work on `boolean` values, but they always evaluate both sides. Use `&&` and `||` for conditions.

## 24. Conditional Statements (`if`, `else if`, `else`)

Conditional statements run code only when a condition is `true`.

```java
int x = 8, y = 7, z = 9;

if (x > y && x > z) {
    System.out.println(x);
} else if (y > z) {
    System.out.println(y);
} else {
    System.out.println(z);  // 9
}
```

- Conditions are checked from top to bottom. Only the **first** match runs.
- `else if` and `else` are optional.
- The condition must be a `boolean`. `if (1)` works in C but not in Java.

### Does indentation matter in Java?

**No.** Java uses braces `{ }` to group code, not spaces. Python uses indentation; Java ignores it.

Without braces, only the **next one statement** belongs to the `if`:

```java
if (false)
    System.out.println("A");
    System.out.println("B");  // prints B: it is not part of the if
```

Indentation still matters to people. Indent properly and always use braces.

## 25. Ternary Operator

A short form of `if`-`else` that gives a value:

```text
condition ? valueIfTrue : valueIfFalse
```

```java
int n = 5;
int result = n % 2 == 0 ? 10 : 20;  // 20
```

It is called ternary because it has three operands. Use it for simple choices; nested ternaries are hard to read.

## 26. `switch` Statement

`switch` compares one value with several fixed options. It is often cleaner than a long `else if` chain.

```java
int day = 2;
switch (day) {
    case 1:
        System.out.println("Monday");
        break;
    case 2:
        System.out.println("Tuesday");
        break;
    default:
        System.out.println("Enter a valid number");
}
```

- `break` leaves the `switch`.
- `default` runs when nothing matches.
- It works with `int`, `byte`, `short`, `char`, `String` and enums, but not with `boolean`, `long`, `float` or `double` in standard Java 25.

**Fall-through:** without `break`, Java continues into the next cases. If both `break` lines above are removed, `day = 2` prints `Tuesday` and also `Enter a valid number`.

### Modern `switch` (Java 14+)

The arrow form needs no `break` and can give a value:

```java
String type = switch (day) {
    case 1, 2, 3, 4, 5 -> "Weekday";
    case 6, 7 -> "Weekend";
    default -> "Invalid";
};
```

## 27. Loops

A loop repeats code while a condition is `true`. Most loops need a **start value**, a **condition** and an **update**.

### `while`

Checks the condition first, then runs:

```java
int i = 1;
while (i <= 4) {
    System.out.println("Hi" + i);
    i++;
}
System.out.println("Bye" + i);  // Bye5
```

If you forget `i++`, the condition never becomes `false` and the loop never stops (an **infinite loop**).

### `do while`

Runs first, then checks, so it runs **at least once**:

```java
int i = 10;
do {
    System.out.println("Hi" + i);  // prints Hi10 once
    i++;
} while (i <= 4);
```

Note the `;` at the end.

### `for`

Keeps the start, condition and update on one line:

```java
for (int i = 1; i <= 4; i++) {
    System.out.println("Hi" + i);
}
```

```text
start → condition → body → update → condition → body → update → ... → stop
        (if false, stop)
```

`i` is declared in the loop, so it does not exist after the loop. All three parts are optional: `for (;;)` is an infinite loop.

### `break` and `continue`

```java
for (int i = 1; i <= 5; i++) {
    if (i == 2) continue;  // skip this round
    if (i == 4) break;     // leave the loop
    System.out.print(i + " ");
}
// 1 3
```

### Nested loops

A loop inside another loop. The inner loop finishes completely for **each** round of the outer loop:

```java
for (int i = 1; i <= 3; i++) {
    for (int j = 1; j <= i; j++) {
        System.out.print("* ");
    }
    System.out.println();
}
```

```text
*
* *
* * *
```

If the outer loop runs `n` times and the inner loop runs `m` times each round, the body runs `n × m` times. With large data this becomes slow.

### Which loop to use

| Loop | Use when |
|---|---|
| `for` | You know how many times to repeat |
| `while` | You do not know how many times, only when to stop |
| `do while` | The code must run at least once |

## 28. Loops in Real Projects

| Situation | Loop | Why |
|---|---|---|
| Reading rows from a database | `while` | You do not know how many rows will come back |
| Reading a file or network data | `while` | Continue until the data ends |
| Server waiting for clients | `while (true)` | It must keep running |
| Going through a list of products | `for` | The size is known |
| Retrying a failed request 3 times | `for` | The limit is known |
| Showing a menu until the user exits | `do while` | The menu must appear at least once |

These are simplified to show the pattern. You will learn the classes later.

```java
// Database: next() moves to the next row and returns false when there are no more
while (resultSet.next()) {
    System.out.println(resultSet.getString("name"));
}

// Network: read until the end of the data, which is marked by -1
int count;
while ((count = input.read(buffer)) != -1) {
    process(buffer, count);
}

// Server: wait for a client, handle it, repeat
while (true) {
    Socket client = server.accept();
    handle(client);
}

// Retry: stop after success or 3 attempts
for (int attempt = 1; attempt <= 3; attempt++) {
    if (sendRequest()) break;
}
```

**Avoid running a database query inside a loop.** With 1,000 users, that means 1,000 trips over the network. Fetch the data in one query where possible. You will meet this again in Hibernate as the **N+1 problem**.

Spring Boot hides many of these loops. Its web server waits for requests, and Spring Data JPA turns rows into objects for you.

## 29. Object-Oriented Programming: Class and Object

**Object-oriented programming (OOP)** means building a program from objects that work together, as in the real world.

Every object has two things:

| | Meaning | Student example | In Java |
|---|---|---|---|
| **Properties** | What it knows | name, age | Variables |
| **Behaviour** | What it does | study, write exam | Methods |

A **class** is the design (blueprint). An **object** is the real thing made from it. One house plan can be used to build many houses.

```text
You write the class → javac compiles it → the JVM creates objects from it

 class Student        ┌→ object: name = "Navin", age = 20
 (one blueprint) ─────┤
                      └→ object: name = "Asha",  age = 22
```

The class is the design you give to the JVM, and the JVM creates the object in memory while the program runs. These are "virtual" objects: they exist in memory and represent real-world things.

### Creating an object

```java
class Student {
    String name;                 // properties
    int age;

    void study() {               // behaviour
        System.out.println(name + " is studying");
    }
}

public class Demo {
    public static void main(String[] args) {
        Student s = new Student();
        s.name = "Navin";
        s.study();               // Navin is studying
    }
}
```

```text
Student    s    =    new Student();
type   reference     creates the object
```

- `new` creates the object in memory.
- `Student()` calls the **constructor**, which sets up the object.
- `s` is a **reference** to the object, not the object itself.
- `.` accesses the variables and methods of the object.

Java is object oriented, but not *purely*, because primitives such as `int` are not objects.

## 30. Why We Need the JDK, JRE and JVM

| | Why it is needed | Who needs it |
|---|---|---|
| **JDK** | To write and compile code, because it has `javac` and other tools | Developers |
| **JRE** | To provide the libraries a program uses, such as `String` and `System` | Anyone running Java |
| **JVM** | To run bytecode on a particular OS, create objects and manage memory | Every running Java program |

Think of cooking: the JDK is the full kitchen with tools, the JRE is what you need to serve the meal, and the JVM is the stove that does the work.

Since Java 11, Oracle does not offer a separate JRE download. You normally install the JDK, which includes everything.

## 31. Methods

A method is a named block of code that does one job. It avoids writing the same code again.

```java
class Computer {
    public void playMusic() {                // no input, returns nothing
        System.out.println("Music playing...");
    }

    public String getMeAPen(int cost) {      // takes an int, returns a String
        if (cost >= 10)
            return "Pen";
        return "Nothing";
    }
}
```

```text
public     String        getMeAPen   (int cost)
access     return type   name        parameters
```

- `void` means the method returns nothing.
- `return` sends a value back and ends the method.
- **Parameters** are the variables in the method (`cost`). **Arguments** are the values you pass (`10`).
- A method runs only when it is called: `obj.getMeAPen(10)`.

## 32. Method Overloading and Overriding

### Overloading: same class, same name, different parameters

```java
class Calculator {
    public int add(int n1, int n2)            { return n1 + n2; }
    public int add(int n1, int n2, int n3)    { return n1 + n2 + n3; }
    public double add(double n1, double n2)   { return n1 + n2; }
}
```

The compiler chooses the method from the arguments: `add(3, 4)` gives 7 and `add(3, 4, 5)` gives 12.

The **number, type or order of types** of the parameters must differ. Changing only the return type is an error. `println` is overloaded, which is why it can print an `int`, a `String` and more.

### Overriding: child class replaces a parent's method

`extends` makes one class inherit from another (covered in detail under inheritance):

```java
class AdvCalc extends Calculator {
    @Override
    public int add(int n1, int n2) {  // same name and parameters as the parent
        return n1 + n2 + 1;
    }
}
```

```java
Calculator obj = new AdvCalc();
System.out.println(obj.add(3, 4));  // 8: the object's version runs
```

`@Override` is optional but recommended. The compiler then reports an error if you are not really overriding anything.

| | Overloading | Overriding |
|---|---|---|
| Where | Usually the same class | Parent and child classes |
| Parameters | Must differ | Must be the same |
| Return type | Can differ | Same, or a subclass of the original |
| Chosen by | Compiler, from the arguments | JVM, from the actual object |
| Also called | Compile-time polymorphism | Runtime polymorphism |

## 33. Stack and Heap Memory

The JVM keeps data mainly in two areas:

| | Stack | Heap |
|---|---|---|
| Stores | Method calls and local variables | Objects and their instance variables |
| Order | Last in, first out (LIFO) | No fixed order |
| Belongs to | One thread | Shared by all threads |
| Cleared | When the method ends | By the garbage collector, when the object is no longer reachable |
| When full | `StackOverflowError` | `OutOfMemoryError` |

### Local and instance variables

| | Local variable | Instance variable |
|---|---|---|
| Declared | Inside a method | Inside a class, outside methods |
| Stored in | Stack | Heap, inside the object |
| Lives until | The method ends | The object is removed |
| Default value | None; you must set it before use | `0`, `false` or `null` |
| Copies | One per method call | One per object |

### Example

```java
class Calculator {
    int num = 5;                    // instance variable

    public int add(int n1, int n2) {
        return n1 + n2;             // n1, n2: local variables
    }
}

public class Demo {
    public static void main(String[] args) {
        int data = 10;
        Calculator obj = new Calculator();
        Calculator obj1 = new Calculator();

        int r1 = obj.add(3, 4);
        obj.num = 8;
        System.out.println(obj.num);   // 8
        System.out.println(obj1.num);  // 5: a separate object
    }
}
```

While `add` is running:

```text
        STACK                              HEAP
┌─ add() ────────────┐
│ n1 = 3             │
│ n2 = 4             │
│ this = 101 ────────┼──────┐
├─ main() ───────────┤      ▼
│ data = 10          │   ┌─ 101 ─────────┐
│ obj  = 101 ────────┼──→│ num = 5       │
│ obj1 = 205 ────────┼─┐ └───────────────┘
└────────────────────┘ │ ┌─ 205 ─────────┐
                       └→│ num = 5       │
                         └───────────────┘
```

1. Each method call gets its own **stack frame** holding its local variables.
2. `new` creates the object in the heap.
3. `obj` is on the stack and holds the **address** of the object. This address is the **link between the stack and the heap**. (101 and 205 are made-up addresses.)
4. When `add` ends, its frame is removed.

The code of a method is stored once in a separate area, the **method area**. It is not copied into every object.

### Two references, one object

```java
Calculator a = new Calculator();
Calculator b = a;  // copies the address, not the object
b.num = 20;
System.out.println(a.num);  // 20
```

**Easy to get wrong:** "primitives are on the stack" is true only for *local* primitives. `num` above is an `int`, but it is in the heap because it belongs to an object.

## 34. Arrays

An **array** stores several values of the same type under one name. Without it, you would need `i`, `j`, `k` and so on for every value.

```java
int[] nums = {3, 7, 2, 4};  // when you know the values
int[] marks = new int[4];   // when you know only the size: [0, 0, 0, 0]

nums[1] = 6;                    // change a value
System.out.println(nums[1]);    // 6
System.out.println(nums.length); // 4
```

- The **index** starts at 0, so the last index is `length - 1`.
- New arrays are filled with default values: `0`, `0.0`, `false` or `null`.
- An invalid index throws `ArrayIndexOutOfBoundsException` at runtime.
- `int[] nums` and `int nums[]` mean the same. The first is preferred.
- An array is an object, so it lives in the **heap**. `nums` holds its address.

```java
for (int i = 0; i < nums.length; i++) {
    System.out.println(nums[i]);
}
```

`System.out.println(nums)` prints something like `[I@1b6d3586`, not the values. Use `Arrays.toString(nums)` (from `java.util.Arrays`).

### Fixed and variable size, compared with C++

| | C++ | Java |
|---|---|---|
| Fixed size | `int arr[5];` | `int[] arr = new int[5];` |
| Size chosen at runtime | `new int[n]` | `new int[n]` |
| Can grow and shrink | `vector<int>` | `ArrayList<Integer>` |
| Memory freed by | You, if you used `new` | Garbage collector |

In Java, `n` can be a runtime value, but the size **cannot change** once the array is created. For a size that changes, use `ArrayList`:

```java
ArrayList<Integer> list = new ArrayList<>();
list.add(5);                      // like push_back
list.add(8);
System.out.println(list.get(0));  // 5
System.out.println(list.size());  // 2
```

`ArrayList` holds objects, so you write `Integer` and not `int`. It is covered in detail under collections.

### Drawbacks of arrays

- The size is fixed.
- All values must be of the same type.
- Inserting or deleting in the middle means shifting the other values.
- Searching an unsorted array means checking the values one by one.
- A large array needs one large continuous block of memory.

The advantage is speed: reading `nums[i]` takes the same time for any `i`.

## 35. Enhanced `for` Loop

Also called **for-each**. It gives you each value without using an index:

```java
for (int n : nums) {
    System.out.println(n);
}
```

Read it as "for each `n` in `nums`".

| Use normal `for` when | Use enhanced `for` when |
|---|---|
| You need the index | You only need the values |
| You want to change array values | You are only reading |
| You want to go backwards or skip | You want every value in order |

**Easy to get wrong:** `n` is a copy, so `n = 0` inside the loop does not change the array.

## 36. Multidimensional and Jagged Arrays

A 2D array is an **array of arrays**, like a table with rows and columns:

```java
int[][] nums = new int[3][4];            // 3 rows, 4 columns
int[][] table = {{1, 2, 3}, {4, 5, 6}};  // 2 rows, 3 columns
System.out.println(table[1][2]);         // 6
```

- `nums.length` is the number of rows.
- `nums[i].length` is the number of columns in row `i`.
- A 3D array is `new int[3][4][5]`.

### Random values

`Math.random()` gives a `double` from 0.0 up to, but not including, 1.0:

```java
int r = (int) (Math.random() * 100);  // 0 to 99
```

**Be careful with the brackets:** `(int) Math.random() * 100` is always `0`. The cast happens first and turns a value such as 0.73 into 0.

```java
for (int i = 0; i < nums.length; i++) {
    for (int j = 0; j < nums[i].length; j++) {
        nums[i][j] = (int) (Math.random() * 100);
    }
}

for (int[] row : nums) {      // each row is an array
    for (int value : row) {
        System.out.print(value + " ");
    }
    System.out.println();
}
```

### Jagged array

The rows have **different lengths**. Leave the column size empty and create each row separately:

```java
int[][] nums = new int[3][];
nums[0] = new int[3];
nums[1] = new int[4];
nums[2] = new int[2];
```

```text
nums ─→ [0] → □ □ □
        [1] → □ □ □ □
        [2] → □ □
```

Use `nums[i].length` in the inner loop, not a fixed number.

## 37. Array of Objects

```java
class Student {
    int rollno;
    String name;
    int marks;
}
```

```java
Student s1 = new Student();
s1.name = "Navin";
s1.marks = 88;

Student[] students = new Student[3];  // 3 empty places, not 3 students
students[0] = s1;

Student s2 = new Student();
s2.name = "Harsh";
s2.marks = 67;
students[1] = s2;

for (Student s : students) {
    if (s != null) {
        System.out.println(s.name + " : " + s.marks);
    }
}
```

`new Student[3]` creates only the array, and every place holds `null`. The array stores **addresses** of objects. Using `students[2].name` before setting `students[2]` throws a `NullPointerException`.

## 38. Strings

A **String** is a sequence of characters. It is a class, so a string is an object.

```java
String s1 = "Navin";              // string literal: normal way
String s2 = new String("Navin");  // using new: rarely needed
```

### Useful methods

For `String s = "Navin";`:

| Method | Result | Meaning |
|---|---|---|
| `s.length()` | `5` | Number of characters |
| `s.charAt(0)` | `'N'` | Character at an index |
| `s.concat(" Reddy")` | `"Navin Reddy"` | Joins; same idea as `+` |
| `s.equals("Navin")` | `true` | Compares the text |
| `s.toUpperCase()` | `"NAVIN"` | Capital letters |
| `s.substring(0, 3)` | `"Nav"` | From index 0 up to, but not including, 3 |

**`length` vs `length()`:** arrays use `nums.length` (a variable). Strings use `s.length()` (a method). `ArrayList` uses `list.size()`.

### `char` array

```java
char[] c = {'J', 'a', 'v', 'a'};
String s = new String(c);        // char array → String
char[] back = s.toCharArray();   // String → char array
```

Unlike C, a Java `char[]` has no `\0` at the end, and a `String` is not a `char[]`. `s[0]` is an error in Java, so use `s.charAt(0)`.

### String constant pool

The **string constant pool** is a special area **inside the heap**. Java stores each string literal there once and reuses it:

```java
String s1 = "Navin";
String s2 = "Navin";
String s3 = new String("Navin");

System.out.println(s1 == s2);       // true:  same object in the pool
System.out.println(s1 == s3);       // false: s3 is a separate object
System.out.println(s1.equals(s3));  // true:  same text
```

```text
  STACK              HEAP (inside the JVM)
┌─────────┐      ┌───────────────────────────┐
│ s1 ─────┼──┐   │  ┌─ String pool ───────┐  │
│ s2 ─────┼──┴───┼─→│  "Navin"            │  │
│         │      │  └─────────────────────┘  │
│ s3 ─────┼──────┼─→ "Navin" (separate)      │
└─────────┘      └───────────────────────────┘
```

**Always compare strings with `.equals()`.** `==` compares addresses.

### Strings are immutable

**Immutable** means it cannot be changed after it is created. **Mutable** means it can.

```java
String name = "Navin";
name.concat(" Reddy");
System.out.println(name);  // Navin: the original did not change

name = name + " Reddy";    // creates a new String; name now points to it
System.out.println(name);  // Navin Reddy
```

The variable `name` can point to another string, but the string object itself never changes.

Why Java does this:

- **Sharing:** many variables can safely use one string from the pool.
- **Security:** a file path or URL cannot change after it has been checked.
- **Threads:** several threads can read it safely.

## 39. `StringBuffer` and `StringBuilder`

These are **mutable** strings: they change the same object instead of creating a new one.

| | `String` | `StringBuffer` | `StringBuilder` |
|---|---|---|---|
| Can change | No | Yes | Yes |
| Thread-safe | Yes | Yes | No |
| Speed when changing often | Slow | Fast | Usually fastest |
| Use for | Normal text | Text changed by several threads (rare) | Building text, such as in a loop |

**Thread-safe** means several threads can use it at the same time without corrupting it. Both classes have the same methods.

```java
StringBuilder sb = new StringBuilder("Navin");
```

Each row continues from the one above:

| Method | `sb` after it | Meaning |
|---|---|---|
| `sb.append(" Reddy")` | `Navin Reddy` | Adds at the end |
| `sb.deleteCharAt(2)` | `Nain Reddy` | Removes the character at an index |
| `sb.insert(0, "Java ")` | `Java Nain Reddy` | Adds at an index |
| `sb.setLength(4)` | `Java` | Cuts to this length; a larger length adds empty (`\0`) characters |
| `sb.toString()` | `Java` | Gives a normal `String` |

### `length()` and `capacity()`

- **`length()`** is the number of characters stored.
- **`capacity()`** is how many it can hold before it needs more memory.

```java
StringBuilder a = new StringBuilder();         // capacity 16
StringBuilder b = new StringBuilder("Navin");  // length 5, capacity 21 (5 + 16)
b.ensureCapacity(100);                         // capacity is now at least 100
```

It grows automatically, like a C++ `vector`. `ensureCapacity()` is useful when you know the text will be large, because it avoids growing many times.

**Why it matters:** `s += "x"` in a loop copies the whole string each time. For 100,000 rounds, one test on this computer took about 750 ms with `String` and about 1 ms with `StringBuilder`.

`sb.equals(...)` does not compare text. Use `sb.toString().equals(...)`.

## 40. `static` and Class Loading

A `static` member belongs to the **class**, so all objects share one copy. A member without `static` belongs to each **object** (instance).

```java
class Mobile {
    String brand;        // instance variables: each object has its own
    int price;
    static String name;  // static variable: shared by all objects

    static {             // static block
        name = "Phone";
        System.out.println("in static block");
    }

    Mobile() {           // constructor
        System.out.println("in constructor");
    }

    void show() {                     // instance method
        System.out.println(brand + " : " + price + " : " + name);
    }

    static void show1(Mobile obj) {   // static method
        System.out.println(obj.brand + " : " + obj.price + " : " + name);
    }
}
```

### Static variable vs instance variable

```java
Mobile a = new Mobile();
a.brand = "Apple";
a.price = 1500;

Mobile b = new Mobile();
b.brand = "Samsung";
b.price = 1700;

Mobile.name = "SmartPhone";  // changes it for every object
a.show();  // Apple : 1500 : SmartPhone
b.show();  // Samsung : 1700 : SmartPhone
```

```text
a ─→ [ brand = "Apple",   price = 1500 ] ─┐
                                          ├─→ Mobile.name = "SmartPhone" (one copy)
b ─→ [ brand = "Samsung", price = 1700 ] ─┘
```

| | Instance variable | Static variable |
|---|---|---|
| Belongs to | Each object | The class |
| Copies | One per object | One in total |
| Created when | The object is created | The class is loaded |
| Use it with | `a.brand` | `Mobile.name` |
| Example use | Name, price, age | Object counter, shared setting, constant |

`a.name` also works but is misleading, because it looks as if only `a` changes. Use the class name.

A common use is counting objects:

```java
class Counter {
    static int count;
    Counter() { count++; }  // Counter.count is 3 after creating 3 objects
}
```

### Static method vs instance method

| | Instance method | Static method |
|---|---|---|
| Called with | An object: `a.show()` | The class: `Mobile.show1(a)` |
| Can directly use instance variables | Yes | **No** |
| Can directly use static variables | Yes | Yes |
| Has `this` | Yes | No |

A static method is called without an object, so Java cannot know **whose** `brand` you mean:

```java
static void test() {
    System.out.println(name);   // works: static
    System.out.println(brand);  // error: non-static variable brand cannot be
                                // referenced from a static context
}
```

**Solution: pass the object.** `show1(Mobile obj)` uses `obj.brand`, so it is clear which object is meant. Creating an object inside the static method also works.

The same rule applies to methods: a static method cannot call an instance method without an object.

**Why `main` is `static`:** the JVM can call it without creating an object. This is also why calling your own non-static method directly from `main` gives the error above.

`static` cannot be used for a local variable inside a method, unlike in C++.

### Static block

A static block sets up static variables. It runs **once**, however many objects you create. A constructor runs once for **each** object.

```java
Mobile a = new Mobile();
Mobile b = new Mobile();
```

```text
in static block
in constructor
in constructor
```

Do not set a static variable in the constructor, because every new object would set it again.

### Class loader: the class comes first, then objects

Before the JVM can create an object, it needs the class. The **class loader** is the part of the JVM that finds the `.class` file and loads it into memory.

```text
new Mobile()
   │
   ├─ First time only:
   │    1. Load        class loader reads Mobile.class
   │    2. Link        check the bytecode; static variables get default values
   │    3. Initialize  set static variables and run static blocks
   │
   └─ Every time:
        4. Create the object in the heap
        5. Run the constructor
```

A class is initialized when it is **first used**, not when the program starts. First use means creating an object, calling a static method or using a static variable. Constants (`static final` with a fixed value) are an exception. If you never use `Mobile`, its static block never runs. Writing only `Mobile m;` does not run it either.

Java has three built-in class loaders:

| Class loader | Loads |
|---|---|
| Bootstrap | Core Java classes such as `String` |
| Platform | Other classes that come with the JDK, such as `java.sql` |
| Application | Your classes and added libraries |

### `Class.forName()`

Loads and initializes a class **without creating an object**:

```java
public static void main(String[] args) throws ClassNotFoundException {
    Class.forName("Mobile");  // prints: in static block
}
```

- The constructor does not run.
- Calling it again does not run the static block again.
- The name is a `String`, so the compiler cannot check it. A wrong name throws `ClassNotFoundException` at runtime, which is why `throws` is needed.
- If the class is in a package, use the full name, such as `"com.example.Mobile"`.

**Where you will see it:** in JDBC, `Class.forName("org.postgresql.Driver")` loads the database driver, and the driver registers itself in its static block. Modern drivers are loaded automatically, so this line is usually not needed now. Spring and Hibernate also load classes by name.

## 41. Encapsulation

**Encapsulation** is one of the four main ideas of OOP. It means keeping data and the methods that use it together in a class, and controlling access to that data.

1. Make the variables `private`.
2. Give access through `public` methods.

```java
class Human {
    private int age;
    private String name;

    public int getAge() {            // getter: reads the value
        return age;
    }

    public void setAge(int age) {    // setter: changes the value
        if (age < 0) {
            throw new IllegalArgumentException("Age cannot be negative");
        }
        this.age = age;
    }

    public String getName() {
        return name;
    }

    public void setName(String name) {
        this.name = name;
    }
}
```

```java
Human obj = new Human();
obj.age = -5;      // error: age has private access in Human
obj.setAge(30);    // works
```

**Why use it:** the setter can reject wrong values, you can make data read-only by not writing a setter, and you can change the inside of the class without breaking other code. A bank balance, for example, should change only through `deposit()` and `withdraw()`.

**Naming:** use `getAge()` and `setAge()`, and `isActive()` for a `boolean`. Spring and Hibernate often rely on these names, so follow them exactly. The course's repo has `SetAge` with a capital `S`, which does not follow the convention.

### Access modifiers

| Modifier | Same class | Same package | Child class in another package | Everywhere |
|---|---|---|---|---|
| `private` | Yes | No | No | No |
| *default* (nothing written) | Yes | Yes | No | No |
| `protected` | Yes | Yes | Yes | No |
| `public` | Yes | Yes | Yes | Yes |

A **package** is a folder of related classes. As a starting point, make variables `private` and make methods `public` only when other classes need them. A top-level class can only be `public` or default.

### Generating code in VS Code

You do not have to type getters, setters and constructors yourself:

1. Write the class and its private variables.
2. Right-click inside the class and choose **Source Action...**
3. Choose **Generate Getters and Setters** or **Generate Constructors**, then select the variables.

This needs the Extension Pack for Java. Eclipse has a **Source** menu, and IntelliJ uses **Alt + Insert**.

## 42. `this` Keyword

`this` refers to the **current object**: the one the method was called on.

### The problem it solves

```java
public void setAge(int age) {
    age = age;       // wrong: the parameter is assigned to itself
}
```

When a local variable and an instance variable have the same name, Java uses the local one. This is called **shadowing**. The object's `age` does not change, and there is no error.

```java
public void setAge(int age) {
    this.age = age;  // object's age = parameter age
}
```

### How the lecture reaches `this`

**Attempt 1: create another object.** This does not work, because it changes a different object:

```java
public void setAge(int age) {
    Human obj1 = new Human();
    obj1.age = age;   // changes the new object, not yours
}
```

**Attempt 2: pass the object.** This works, but you write `obj` twice:

```java
public void setAge(int age, Human obj) {
    obj.age = age;
}

obj.setAge(30, obj);
```

**Solution: `this`.** Java already gives the method the current object, so `obj.setAge(30)` is enough. Inside the method, `this` is `obj`.

### Passing an object to a method

Java copies the **address**, so both variables refer to the same object:

```java
static void birthday(Human h) {
    h.setAge(h.getAge() + 1);  // changes the original object
}

static void replace(Human h) {
    h = new Human();           // changes only the local copy of the address
}
```

Java is always **pass by value**. For objects, the value passed is the address. Java has no C++-style `&` reference parameter.

## 43. Constructors

A **constructor** sets up an object when it is created. It runs automatically with `new`.

Rules:

- It has the **same name as the class**.
- It has **no return type**, not even `void`.
- It runs once for each object.

```java
class Human {
    private int age;
    private String name;

    public Human() {                      // no parameters
        age = 12;
        name = "John";
    }

    public Human(int age, String name) {  // parameterized
        this.age = age;
        this.name = name;
    }
}
```

```java
Human h1 = new Human();             // John, 12
Human h2 = new Human(18, "Navin");  // Navin, 18
```

| | Method | Constructor |
|---|---|---|
| Name | Any | Same as the class |
| Return type | Required (or `void`) | None |
| Called | By you, any number of times | By `new`, once per object |

### Types of constructors

- **Default constructor:** added by the compiler when you write **no** constructor. It has no parameters.
- **No-argument constructor:** one you write yourself with no parameters. The lecture calls this "default" too.
- **Parameterized constructor:** takes values.

**Easy to get wrong:** if you write only `Human(int age, String name)`, Java no longer adds the default one, and `new Human()` is an error. Hibernate needs a no-argument constructor, so you will often write both.

If you write `void Human() { }`, it compiles, but it is a normal method and not a constructor.

### Constructor overloading

A class can have several constructors with different parameters, as above. Use `this(...)` to call one from another and avoid repeating code:

```java
public Human() {
    this(12, "John");  // calls Human(int, String)
}
```

## 44. Naming Conventions

Java uses **camel casing**: words are joined without spaces, and each new word starts with a capital letter.

| For | Style | Examples |
|---|---|---|
| Class and interface | Every word starts with a capital (PascalCase) | `Calc`, `Runnable`, `MyData` |
| Variable and method | First word small, next words capital (camelCase) | `marks`, `show()`, `showMyMarks()` |
| Constant | All capitals, words joined with `_` | `PI`, `BRAND`, `MAX_SIZE` |
| Package | All small letters | `com.telusko.app` |

The style tells you what a name is, even without seeing its declaration:

| Name | What it is |
|---|---|
| `age` | Variable |
| `DATA` | Constant |
| `show()` | Method: small letter with brackets |
| `Human()` | Constructor: capital letter with brackets |

These are conventions, not rules. The code compiles without them, but other developers expect them. `show_my_marks()` (snake_case) is common in Python, not in Java.

## 45. Creating and Assigning Objects

`Human obj = new Human();` does two separate things:

```java
Human obj;          // 1. declare a reference: on the stack, no object yet
obj = new Human();  // 2. create the object in the heap and store its address
```

Assigning one reference to another copies the **address**, not the object:

```java
Human a = new Human();
Human b = a;       // one object, two references
b = new Human();   // b now refers to a second object; a is unchanged
```

### Anonymous object

An object created without storing its address in a variable:

```java
new Human();                             // created, but cannot be used again
new Human(18, "Navin").getAge();         // created and used once
students[0] = new Student();             // stored in an array, so it can be reused
```

| | Named object | Anonymous object |
|---|---|---|
| Code | `Human h = new Human();` | `new Human();` |
| Can be used again | Yes | No |
| Use when | You need it several times | You need it once |

Each `new` creates a new object, so `new A().show(); new A().show();` creates two. Once nothing refers to an object, the garbage collector can remove it.

## 46. OOP Concepts

Object-oriented programming has four main ideas:

| Concept | Meaning | Example |
|---|---|---|
| **Encapsulation** | Keep data private and control access to it | `private int age` with `getAge()` |
| **Inheritance** | A class gets the members of another class | `class AdvCalc extends Calc` |
| **Polymorphism** | One name, many behaviours | Overloading and overriding |
| **Abstraction** | Show what something does and hide how | You call `println()` without knowing how it works |

Encapsulation is in section 41. Inheritance comes next. Polymorphism and abstraction come later.

## 47. Inheritance

**Inheritance** lets a class reuse the variables and methods of another class. Without it, an advanced calculator would have to copy `add()` and `sub()` from the basic one.

```java
class Calc {                          // parent
    public int add(int n1, int n2) { return n1 + n2; }
    public int sub(int n1, int n2) { return n1 - n2; }
}

class AdvCalc extends Calc {          // child
    public int multi(int n1, int n2) { return n1 * n2; }
    public int div(int n1, int n2)   { return n1 / n2; }
}
```

```java
AdvCalc obj = new AdvCalc();
System.out.println(obj.add(4, 5));    // 9: from Calc
System.out.println(obj.multi(5, 3));  // 15: from AdvCalc
```

### Which one is the parent?

```text
class  AdvCalc  extends  Calc
       child             parent
       (left)            (right)
```

Read it as "AdvCalc **is a** Calc, with extra features". The class **after** `extends` is the parent.

| Parent | Child |
|---|---|
| Also called **super** or **base** class | Also called **sub** or **derived** class |
| `Calc` | `AdvCalc` |
| Cannot use the child's methods | Can use the parent's accessible methods |

In C++ this is `class AdvCalc : public Calc`.

### "is a" and "has a"

| | "is a" | "has a" |
|---|---|---|
| Relationship | Inheritance | Composition |
| Code | `extends` | An object as an instance variable |
| Example | Dog **is an** Animal | Car **has an** Engine |

```java
class Engine {
    void start() { System.out.println("Engine started"); }
}

class Car {
    private Engine engine = new Engine();  // Car has an Engine

    void drive() { engine.start(); }
}
```

Say the sentence to check your design. "Car is an Engine" is wrong, so `Car extends Engine` is wrong too. Spring uses "has a" heavily: a controller has a service, and a service has a repository.

### What the child cannot use

- `private` members of the parent. They exist inside the object, but only the parent's methods can use them directly. Use getters and setters.
- Constructors are not inherited. The child calls them with `super()`.

### `.java` and `.class` files

Each class gets its own `.class` file. Compiling one `Demo.java` with three classes gives:

```text
Demo.java ──javac──→ Calc.class, AdvCalc.class, Demo.class
```

If the classes are in separate files, `javac Demo.java` normally also compiles the classes it needs. A `.java` file can have only one `public` class, and the file must have its name.

## 48. Types of Inheritance

| Type | Structure | With classes in Java |
|---|---|---|
| **Single** | `A ← B` | Yes |
| **Multilevel** | `A ← B ← C` | Yes |
| **Hierarchical** | `A ← B` and `A ← C` | Yes |
| **Multiple** | One child with two parents | **No** |

### Multilevel

```java
class VeryAdvCalc extends AdvCalc {
    public double power(int n1, int n2) { return Math.pow(n1, n2); }
}
```

```text
Calc              add, sub
  ↑
AdvCalc           multi, div          + add, sub
  ↑
VeryAdvCalc       power               + multi, div, add, sub
```

A `VeryAdvCalc` object can use all five methods.

### Why multiple inheritance does not work

```java
class C extends A, B { }  // error
```

Suppose `A` and `B` both have `show()`:

```text
   A: show()     B: show()
          ↖       ↗
              C
       c.show() → which one?
```

This is the **ambiguity problem**. Java avoids it by allowing only one parent class. C++ allows multiple parents and leaves you to resolve the conflict.

A Java class can have only one parent class, but it can implement several **interfaces**, which you will learn later.

## 49. `this` and `super`

| | `this` | `super` |
|---|---|---|
| Refers to | The current object | The parent part of the current object |
| Variable | `this.num` | `super.num` |
| Method | `this.show()` | `super.show()` |
| Constructor | `this()` calls another constructor of the **same** class | `super()` calls a constructor of the **parent** |

### With variables

```java
class A {
    int num = 1;
}

class B extends A {
    int num = 2;

    void print() {
        int num = 3;
        System.out.println(num);        // 3: local
        System.out.println(this.num);   // 2: this class
        System.out.println(super.num);  // 1: parent class
    }
}
```

### With constructors

**The parent's constructor runs before the rest of the child's constructor.** If you do not write `this()` or `super()`, Java adds `super();` for you.

```java
class A {
    A()      { System.out.println("in A"); }
    A(int n) { System.out.println("in A int"); }
}

class B extends A {
    B() {
        // Java adds super(); here
        System.out.println("in B");
    }

    B(int n) {
        this();  // calls B()
        System.out.println("in B int");
    }

    B(String s) {
        super(5);  // calls A(int)
        System.out.println("in B String");
    }
}
```

| Code | Output |
|---|---|
| `new B()` | `in A`, `in B` |
| `new B(5)` | `in A`, `in B`, `in B int` |
| `new B("x")` | `in A int`, `in B String` |

**Rules:**

- A constructor can call `this()` or `super()`, not both.
- The call was always required to be the first statement. Java 25 allows some code before it, such as checking a parameter, but that code cannot use the object yet.
- `this` and `super` cannot be used in a static method.

**Easy to get wrong:** if the parent has only `A(int n)`, then `B() { }` is an error, because the added `super()` finds no matching constructor. Write `super(5)` yourself.

## 50. Every Class Extends `Object`

If a class has no `extends`, Java makes it extend `Object`:

```java
class A { }                 // what you write
class A extends Object { }  // what it means
```

```text
Object ← A ← B
```

So every class inherits from `Object`, directly or through its parent. Even `A` calls `super()`, which is the constructor of `Object`.

That is why every object already has methods such as:

| Method | Default behaviour |
|---|---|
| `toString()` | Returns the class name and hash code, such as `Calc@1b6d3586` |
| `equals()` | Checks whether both are the same object, like `==` |
| `hashCode()` | Returns a number used by collections such as `HashMap` |

`println(obj)` calls `toString()`. `String` overrides `equals()`, which is why it compares text.

**Is this multiple inheritance?** No. `B extends A` does not extend `Object` directly; it reaches it through `A`. That is multilevel.

## 51. Overloading and Overriding with Inheritance

Section 32 explains the basic difference. With inheritance, both can happen in the child:

```java
class A {
    void show()   { System.out.println("in A show"); }
    void config() { System.out.println("in A config"); }
}

class B extends A {
    @Override
    void show() {                // overriding: same name and parameters
        super.show();            // optional: also run the parent's version
        System.out.println("in B show");
    }

    void show(String s) {        // overloading: different parameters
        System.out.println("B show " + s);
    }
}
```

```java
B obj = new B();
obj.show();      // in A show, in B show
obj.show("hi");  // B show hi
obj.config();    // in A config: not overridden, so the parent's version runs
```

**How Java finds an overridden method:** it looks in the object's own class first, then the parent, then the parent's parent, up to `Object`.

### Overriding rules

- The name and parameters must be the same.
- The return type must be the same, or a subclass of the original.
- Access cannot become stricter. A `public` method cannot become `private`, `protected` or default.
- `final`, `private` and `static` methods cannot be overridden.
- Use `@Override`. A spelling mistake such as `shwo()` then gives an error instead of silently creating a new method.

## 52. Packages

A **package** is a folder that groups related classes. It keeps code organised, avoids name clashes (two classes can both be called `Calc` in different packages) and works with access modifiers.

```text
project
├── tools
│   └── Calc.java     → package tools;
└── app
    └── Demo.java     → package app;
```

```java
package tools;         // first statement in the file; matches the folder

public class Calc {
    public int add(int n1, int n2) { return n1 + n2; }
}
```

```java
package app;

import tools.Calc;     // needed because Calc is in another package

public class Demo {
    public static void main(String[] args) {
        Calc obj = new Calc();
        System.out.println(obj.add(4, 5));  // 9
    }
}
```

Compile and run from the `project` folder. Use the full class name to run it:

```powershell
javac -d out app/Demo.java
java -cp out app.Demo
```

`Calc` and `add()` must be `public` to be used from another package.

### Import

| Import | Meaning |
|---|---|
| `import java.util.ArrayList;` | One class |
| `import java.util.*;` | All classes in `java.util`, but **not** in packages inside it |
| `import java.lang.*;` | Never needed; Java does it for you |

`String`, `System`, `Object` and `Math` are in `java.lang`, so you never import them. `ArrayList` and `Scanner` are in `java.util`, so you do.

`import` does not copy code or make the program slower. It only lets you write `ArrayList` instead of `java.util.ArrayList`. It is not like `#include` in C++.

### Package names

Companies use their web domain in reverse, because domains are unique: `com.google.calculation`. Use small letters. Spring Boot projects follow this too, such as `com.example.demo`.

### Where do `System` and `Object` come from?

**Java provides them.** The lecturer did not write them. They come with the JDK, and the source code is included in the file `lib\src.zip` in your JDK folder.

To read one in VS Code:

- Hold **Ctrl** and click the name, such as `System` or `String`, or put the cursor on it and press **F12**.
- Or press **Ctrl + T** and type `Object`.

The file is read-only. This is the real `toString()` in `Object.java`:

```java
public String toString() {
    return getClass().getName() + "@" + Integer.toHexString(hashCode());
}
```

If you open a library without its source, VS Code shows code rebuilt from the `.class` file (**decompiled** code).

You can also read the [official Java documentation](https://docs.oracle.com/en/java/javase/25/docs/api/).

### Packages made by other people

| Source | Examples | How you get it |
|---|---|---|
| JDK | `java.util`, `java.lang` | Already installed |
| Your project | `tools`, `app` | You write it |
| Third party | Spring, Hibernate, database drivers | Download it |

Third-party libraries come as **JAR** files, which are zipped `.class` files. Search for them on [mvnrepository.com](https://mvnrepository.com/) or [Maven Central](https://central.sonatype.com/). **Maven** is a tool that downloads them for you when you list them in a file called `pom.xml`. It has its own part later in the video.

## 53. Access Modifiers in Detail

The table in section 41 shows who can access what. Here is how it looks in code:

```java
package tools;

public class Calc {
    public int a = 1;
    protected int b = 2;
    int c = 3;             // default: no keyword
    private int d = 4;
}
```

From a class in **another package**:

| Code | Result |
|---|---|
| `new Calc().a` | Works |
| `new Calc().b` | Error, unless a child class uses its own inherited `b` |
| `new Calc().c` | Error |
| `new Calc().d` | Error |

From another class in the **same package**, everything except `d` works.

**Default** access is also called **package-private**. There is no keyword for it. (`default` is a keyword, but it is used in `switch` and interfaces.)

**`protected` in another package:** a child class can use the inherited variable on itself, but not through a parent object:

```java
package app;
import tools.Calc;

class Sub extends Calc {
    int get()  { return b; }             // works
    int get2() { return new Calc().b; }  // error
}
```

### Which one to use

| For | Usually |
|---|---|
| Instance variables | `private` |
| Methods that other classes call | `public` |
| Helper methods inside the class | `private` |
| Methods meant for child classes | `protected` |

Avoid leaving out the modifier unless you want package-only access. Local variables cannot have an access modifier.

## 54. Polymorphism and Dynamic Method Dispatch

**Polymorphism** means "many forms": the same name behaves in different ways.

| | Compile-time polymorphism | Runtime polymorphism |
|---|---|---|
| Done by | Overloading | Overriding |
| Decided by | Compiler, from the arguments | JVM, from the actual object |
| Also called | Static or early binding | Dynamic or late binding |
| Example | `add(int, int)` and `add(int, int, int)` | `A.show()` and `B.show()` |

### A parent reference can hold a child object

```java
A obj = new B();  // works if B extends A
B obj = new A();  // error: A cannot be converted to B
```

Think of it as "is a". Every laptop is a computer, so `Computer c = new Laptop();` is fine. Not every computer is a laptop, so the reverse is not allowed.

### Dynamic method dispatch

When a parent reference calls an overridden method, the JVM runs the version of the **actual object**, at runtime:

```java
class A { void show() { System.out.println("in A show"); } }
class B extends A { @Override void show() { System.out.println("in B show"); } }
class C extends A { @Override void show() { System.out.println("in C show"); } }
```

```java
A obj = new A();
obj.show();       // in A show
obj = new B();
obj.show();       // in B show
obj = new C();
obj.show();       // in C show
```

The same line, `obj.show()`, gives three results.

**The rule to remember:**

```text
A    obj   =   new B();
│                  │
│                  └─ object type: decides WHICH overridden method runs
└─ reference type: decides WHAT you are allowed to call
```

So if `B` has an extra method `only()`, `obj.only()` is an error, because `A` does not have it.

This applies only to instance methods. Variables and static methods use the **reference type**: if both classes have `num`, `obj.num` gives `A`'s.

**Why it is useful:** you can write code for the parent and it works with any child, even one written later. Spring uses this idea everywhere.

### What about `virtual` in C++?

Java has no `virtual` keyword, because it does not need one:

| | C++ | Java |
|---|---|---|
| Overridable by default | No, you write `virtual` | Yes, every normal instance method |
| To prevent overriding | Leave out `virtual`, or use `final` | `final` |
| Marking an override | `override` (optional) | `@Override` (optional) |
| Pure virtual method | `virtual void f() = 0;` | `abstract void f();` |
| Code | `A* obj = new B();` | `A obj = new B();` |

In Java, `final`, `private` and `static` methods and constructors are not virtual.

### Upcasting and downcasting

| | Upcasting | Downcasting |
|---|---|---|
| Direction | Child → parent | Parent → child |
| Code | `A obj = new B();` | `B b = (B) obj;` |
| Automatic | Yes | No, you write the cast |
| Safe | Always | Only if the object really is a `B` |

```java
A obj = new B();
B b = (B) obj;        // works: the object is a B
b.only();

B bad = (B) new A();  // compiles, but throws ClassCastException at runtime
```

Check before downcasting:

```java
if (obj instanceof B b) {  // Java 16+: checks and casts together
    b.only();
}
```

Casting changes only the reference type. The object stays the same.

#### Does casting lose data?

| | Primitive casting | Object casting |
|---|---|---|
| Example | `int i = (int) 4.5;` | `B b = (B) obj;` |
| What changes | The value: a new value is made | Only the reference type |
| Data loss | **Possible**: 4.5 becomes 4 | **None** |
| If it is wrong | Wrong value, no error | `ClassCastException` |

After upcasting, you cannot *call* the child's extra methods, but they are only hidden, not lost. Downcasting makes them available again.

## 55. `final` Keyword

`final` means "cannot be changed". It works on three things:

| Used on | Effect |
|---|---|
| Variable | Cannot be assigned again |
| Method | Cannot be **overridden** |
| Class | Cannot be **inherited** |

```java
final int num = 8;
num = 9;                      // error

final class Calc { }
class AdvCalc extends Calc { }  // error: cannot inherit from final Calc

class A {
    final void show() { }
}
class B extends A {
    void show() { }           // error: cannot override
}
```

- `String` is a `final` class, so nobody can extend it and change how it behaves.
- A `final` method is still inherited and can be called. It only cannot be overridden. It can be overloaded.
- A `final` instance variable must be set where it is declared or in the constructor.
- Constants are usually `static final`: `static final double PI = 3.14159;`

**Easy to get wrong:** for an object or array, `final` protects the **reference**, not the contents:

```java
final int[] arr = {1};
arr[0] = 5;          // works
arr = new int[3];    // error
```

In C++, `const` is similar for variables, but Java's `final` does not make an object read-only.

## 56. `toString()`, `equals()` and `hashCode()`

Every class inherits these from `Object`. You override them to make them useful.

### `toString()` and `toHexString()`

Without overriding, printing an object shows its class name and hash code:

```java
System.out.println(obj);  // Laptop@1b6d3586
```

- `println(obj)` calls `obj.toString()`.
- `hashCode()` gives an `int`. It is not guaranteed to be the memory address.
- `Integer.toHexString(n)` converts a number to hexadecimal text: `Integer.toHexString(255)` is `"ff"`.

### `==` and `.equals()`

| | `==` | `.equals()` |
|---|---|---|
| Primitives | Compares values | Cannot be used |
| Objects | Same object? | Same as `==`, unless the class overrides it |
| `String` | Same object? | Same text? |

Two laptops with the same model and price are different objects, so `equals()` gives `false` until you override it.

### A complete example

```java
import java.util.Objects;

class Laptop {
    String model;
    int price;

    Laptop(String model, int price) {
        this.model = model;
        this.price = price;
    }

    @Override
    public String toString() {
        return model + " : " + price;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;                                // same object
        if (o == null || getClass() != o.getClass()) return false; // wrong type
        Laptop that = (Laptop) o;                                  // downcast
        return price == that.price && Objects.equals(model, that.model);
    }

    @Override
    public int hashCode() {
        return Objects.hash(model, price);
    }
}
```

```java
Laptop a = new Laptop("Lenovo", 1000);
Laptop b = new Laptop("Lenovo", 1000);
System.out.println(a);            // Lenovo : 1000
System.out.println(a == b);       // false
System.out.println(a.equals(b));  // true
```

**If you override `equals()`, override `hashCode()` too.** Equal objects must have equal hash codes, or `HashSet` and `HashMap` will not find them.

**Easy to get wrong:** the parameter must be `Object`. The course's repo writes `equals(Laptop that)`. That **overloads** `equals()` instead of overriding it. It works when you call it directly with a `Laptop`, but collections do not use it. `@Override` catches this mistake.

You do not have to type these. In VS Code, use **Source Action... → Generate hashCode() and equals()** and **Generate toString()**.

## 57. Wrapper Classes

A **wrapper class** is the object version of a primitive type. Every primitive has one:

| Primitive | Wrapper | | Primitive | Wrapper |
|---|---|---|---|---|
| `byte` | `Byte` | | `float` | `Float` |
| `short` | `Short` | | `double` | `Double` |
| `int` | **`Integer`** | | `char` | **`Character`** |
| `long` | `Long` | | `boolean` | `Boolean` |

Only `Integer` and `Character` have a different name. The others just start with a capital.

### Why we need them

- Collections hold only objects: `ArrayList<Integer>` works, `ArrayList<int>` does not.
- A wrapper can be `null`, which means "no value". An `int` cannot. This is useful for empty database columns.
- They have useful methods, such as `Integer.parseInt()`.

Primitives are faster and use less memory, so use them unless you need an object.

### Boxing and unboxing

```text
        boxing →
 int  7          Integer [ 7 ]
        ← unboxing
```

| | Direction | Manual | Automatic |
|---|---|---|---|
| **Boxing** | Primitive → object | `Integer n = Integer.valueOf(7);` | `Integer n = 7;` (**autoboxing**) |
| **Unboxing** | Object → primitive | `int x = n.intValue();` | `int x = n;` (**auto-unboxing**) |

```java
int num = 7;
Integer num1 = num;          // autoboxing
int num2 = num1.intValue();  // unboxing
int num3 = num1;             // auto-unboxing
```

In the automatic form, the compiler adds `valueOf()` and `intValue()` for you. Normally you use the automatic form.

`new Integer(7)` is the old way. It is **deprecated** (should no longer be used), so use `Integer.valueOf(7)` or autoboxing.

### Converting text to numbers

Data from a user, file or web request often arrives as text:

```java
String str = "12";
int n = Integer.parseInt(str);
System.out.println(n + 2);              // 14
double d = Double.parseDouble("6.5");   // 6.5
String s = String.valueOf(12);          // "12": number to text
```

| Method | Returns |
|---|---|
| `Integer.parseInt("12")` | `int` |
| `Integer.valueOf("12")` | `Integer` |

`Integer.parseInt("12a")` throws a `NumberFormatException`.

Also useful: `Integer.MAX_VALUE`, `Integer.MIN_VALUE` and `Integer.toBinaryString(5)`, which gives `"101"`.

### Easy to get wrong

**Comparing with `==`:**

```java
Integer a = 127, b = 127;
Integer c = 128, d = 128;
System.out.println(a == b);       // true
System.out.println(c == d);       // false
System.out.println(c.equals(d));  // true
```

Java reuses `Integer` objects from -128 to 127 (the **Integer cache**). Other values are normally separate objects, and `==` compares objects. Always use `.equals()` for wrappers.

**Unboxing `null`:**

```java
Integer n = null;
int x = n;  // NullPointerException
```

**Different types:** `Long n = 5;` is an error, because `5` is an `int`. Write `5L`.

Wrapper objects are immutable, like `String`.

## 58. `abstract` Keyword

`abstract` means "not complete". It can be used on methods and classes.

- An **abstract method** has no body. It says *what* must be done, not *how*.
- An **abstract class** cannot be used to create objects. It is meant to be extended.

```java
abstract class Car {
    public abstract void drive();       // no body, ends with ;
    public abstract void fly();

    public void playMusic() {           // normal method
        System.out.println("play music");
    }
}

abstract class WagonR extends Car {     // fly() is still missing, so it stays abstract
    @Override
    public void drive() { System.out.println("Driving..."); }
}

class UpdatedWagonR extends WagonR {    // concrete class: everything is complete
    @Override
    public void fly() { System.out.println("Flying..."); }
}
```

```java
Car obj = new Car();            // error: Car is abstract; cannot be instantiated
Car obj2 = new WagonR();        // error: WagonR is abstract too
Car obj3 = new UpdatedWagonR(); // works
obj3.drive();                   // Driving...
obj3.playMusic();               // play music
```

### Why use it

Every car must drive, but each car drives differently. The parent cannot write a sensible `drive()`, and an empty one is risky because a child could forget to override it. With `abstract`, the **compiler forces** the child to write it.

You can also write code that works for every car, using dynamic method dispatch:

```java
static void start(Car c) {
    c.drive();  // runs the version of the actual car
}
```

### Rules

| Rule | Reason |
|---|---|
| An abstract method must be in an abstract class (or an interface) | A normal class must be complete |
| You cannot create an object of an abstract class | Some methods may have no body |
| The child must implement **all** abstract methods, or be `abstract` itself | Otherwise the child is incomplete |
| An abstract class can have normal methods, variables and constructors | Children reuse them |
| An abstract class can have **zero** abstract methods | Useful when you only want to prevent creating objects |
| An abstract method cannot be `final`, `private` or `static` | It must be overridden, and these prevent that |
| A class cannot be `abstract` and `final` | One needs a child, the other forbids it |

A class that is not abstract is called a **concrete class**.

**Easy to get wrong:**

- You cannot create an *object* of `Car`, but you can have a *reference*: `Car obj = new UpdatedWagonR();`.
- An abstract class can have a constructor. It runs through `super()` when a child object is created.
- `void drive() { }` is not abstract. It has a body, even though the body is empty.

### Compared with C++

| C++ | Java |
|---|---|
| `virtual void drive() = 0;` | `abstract void drive();` |
| A class is abstract if it has a pure virtual function | You must write `abstract` on the class |

This is **abstraction**, the fourth OOP concept from section 46. Interfaces, which come later, are the other main way to do it.

## 59. Inner Classes

An **inner class** is a class inside another class. Use it when a class is useful only to its outer class.

```java
class A {
    private int age = 20;

    class B {                    // inner class
        void config() {
            System.out.println("in config " + age);  // can use A's private members
        }
    }

    static class C {             // static nested class
        void config() {
            System.out.println("in static config");
        }
    }
}
```

### Creating the objects

```java
A obj = new A();
A.B obj1 = obj.new B();  // needs an object of A
obj1.config();           // in config 20

A.C obj2 = new A.C();    // static: no object of A needed
obj2.config();
```

| | Inner class | Static nested class |
|---|---|---|
| Belongs to | An object of the outer class | The outer class itself |
| Create with | `obj.new B()` | `new A.C()` |
| Can directly use the outer instance variables | Yes | No |

This is the same rule as for `static` methods in section 40. Only a nested class can be `static`, not a top-level class.

The compiler creates `A.class`, `A$B.class` and `A$C.class`.

## 60. Anonymous Inner Class

A class **without a name**, written and created at the same place. Use it when you need a changed version of a class only once.

```java
class A {
    void show() { System.out.println("in A show"); }
}
```

```java
A obj = new A() {            // a nameless child of A
    @Override
    void show() {
        System.out.println("in new show");
    }
};                           // note the ;
obj.show();                  // in new show
```

Without it, you would write `class B extends A { ... }` and use it once. The compiler names the class itself, such as `Demo$1.class`.

### With an abstract class or interface

```java
abstract class Shape {
    abstract void draw();
}

Shape s = new Shape() {
    @Override
    void draw() { System.out.println("drawing"); }
};
```

This does **not** create an object of the abstract class. It creates an object of a nameless child class. You must implement **all** abstract methods. The course's repo has an example (13.4) that leaves one out, so it does not compile.

**Anonymous object and anonymous class are different:** `new A();` is an object without a variable name. `new A() { ... };` is a class without a name.

## 61. Interfaces

An **interface** is a design: it says *what* a class must do, not *how*.

```java
interface Computer {
    void code();       // public abstract, automatically
}

class Laptop implements Computer {
    @Override
    public void code() { System.out.println("code, compile, run"); }
}

class Desktop implements Computer {
    @Override
    public void code() { System.out.println("code, compile, run: faster"); }
}
```

### Why we need interfaces

A developer needs a computer. If the method accepts only a `Laptop`, a desktop does not work:

```java
class Developer {
    void devApp(Laptop lap) { lap.code(); }   // works only with Laptop
}
```

With the interface, it works with any computer, even one written later:

```java
class Developer {
    void devApp(Computer c) { c.code(); }
}

Developer navin = new Developer();
navin.devApp(new Laptop());
navin.devApp(new Desktop());
```

This is **loose coupling**: `Developer` depends on the design, not on one specific class. Spring is built on this idea. Your code asks for an interface, and Spring supplies the object.

Interfaces also let a class have several parent types, which `extends` does not allow.

### What is automatic in an interface

| You write | Java treats it as |
|---|---|
| `void show();` | `public abstract void show();` |
| `int AGE = 44;` | `public static final int AGE = 44;` |

- The implementing method must be `public`. Leaving it out is an error, because it makes the access stricter.
- A variable needs a value immediately and cannot be changed: `A.AGE = 50;` is an error.
- Use a variable with the interface name: `A.AGE`.
- An interface has no constructor, and `new Computer()` is an error.
- A reference works: `Computer c = new Laptop();`

### Why variables are `static` and `final` (memory)

You cannot create an object of an interface, so it has no instance of its own in the heap to hold instance variables. Its variables are therefore `static`: one copy belongs to the interface itself.

```text
STACK                  HEAP
c (address) ─────────→ Laptop object   (an object of the class, never of the interface)

Computer.AGE ────────→ one copy, belongs to the interface
```

They are `final` because every implementing class shares that copy, so no class should be able to change it.

### `extends` or `implements`

| From → to | Keyword |
|---|---|
| class → class | `extends` (only one) |
| class → interface | `implements` (one or more) |
| interface → interface | `extends` (one or more) |

```java
interface A { void show(); }
interface X { void run(); }
interface Y extends X { }

class B implements A, Y {   // must write show() and run()
    public void show() { System.out.println("in show"); }
    public void run()  { System.out.println("running..."); }
}
```

With both, `extends` comes first: `class C extends P implements A, Y`.

**Why multiple interfaces work:** if two interfaces have the same abstract method, there is no body to choose between. The class writes one version for both, so there is no ambiguity.

The **reference type** decides what you can call: with `A obj = new B();`, `obj.run()` is an error.

### `default` and `static` methods (Java 8+)

An interface can also have methods with a body:

```java
interface A {
    void show();
    default void hello() { System.out.println("hello"); }  // inherited; can be overridden
    static void help()   { System.out.println("help"); }   // called as A.help()
}
```

`default` methods let you add a method to an old interface without breaking the classes that use it. If two interfaces have the same `default` method, the class must override it.

### Interface vs abstract class

| | Abstract class | Interface |
|---|---|---|
| Keyword | `extends` | `implements` |
| How many | One | Many |
| Instance variables | Yes | No |
| Constructor | Yes | No |
| Methods with a body | Yes | Only `default`, `static` and `private` |
| Use when | Related classes share code and data | Classes must follow the same design |

In C++, the closest thing is a class with only pure virtual functions.

### Types of interface

| Type | Abstract methods | Example |
|---|---|---|
| Normal | Two or more | `List` |
| **Functional** | Exactly one | `Runnable` |
| **Marker** | None | `Serializable` |

A marker interface only labels a class. `Serializable` says that its objects may be converted to bytes.

## 62. Functional Interfaces and Lambda Expressions

A **functional interface** has exactly **one abstract method**. It is also called a **SAM** (Single Abstract Method) interface. It can still have `default` and `static` methods.

```java
@FunctionalInterface      // optional: gives an error if there is not exactly one
interface A {
    void show(int i);
}
```

### From class to lambda

A **lambda expression** is a short way to implement a functional interface.

```java
// 1. Anonymous inner class
A obj = new A() {
    @Override
    public void show(int i) {
        System.out.println("in show " + i);
    }
};

// 2. Lambda: the same thing
A obj = i -> System.out.println("in show " + i);

obj.show(5);  // in show 5
```

```text
  i         ->        System.out.println("in show " + i)
parameters  arrow     body of the method
```

Java knows you mean `show()`, because it is the only abstract method. That is why a lambda works only with a functional interface.

### Forms

| Case | Example |
|---|---|
| No parameters | `() -> System.out.println("Hi")` |
| One parameter | `i -> System.out.println(i)` |
| Two parameters | `(i, j) -> i + j` |
| Several statements | `(i, j) -> { int r = i * j; return r; }` |

With a return value:

```java
interface Add {
    int add(int i, int j);
}

Add obj = (i, j) -> i + j;          // no return keyword without { }
System.out.println(obj.add(5, 4));  // 9
```

With `{ }`, you must write `return` yourself if the method returns a value.

**Limit:** a lambda can use a local variable from outside only if the variable never changes after it is set (**effectively final**).

Lambdas are similar to C++ lambdas such as `[](int i, int j) { return i + j; }`. You will use them often with collections, streams and Spring Security.

## 63. Enums

An **enum** is a type with a fixed list of **named constants**. Use it when only a few values are allowed, such as days, order status or user roles.

```java
enum Status {
    RUNNING, FAILED, PENDING, SUCCESS
}
```

```java
Status s = Status.PENDING;
Status t = Status.NO_IDEA;  // error: not in the list
```

Compared with a `String` such as `"pending"`, the compiler catches spelling mistakes. Constants are normally written in capitals; the course's repo uses `Running`.

### Methods

Type `s.` in VS Code to see all of them. For `s = Status.PENDING`:

| Method | Result | Meaning |
|---|---|---|
| `s.ordinal()` | `2` | Position, starting from 0 |
| `s.name()` | `"PENDING"` | Name as text |
| `Status.values()` | `Status[]` | Array of all constants |
| `Status.valueOf("FAILED")` | `Status.FAILED` | Text → constant; must match exactly |

```java
for (Status st : Status.values()) {
    System.out.println(st + " : " + st.ordinal());
}
```

```text
RUNNING : 0
FAILED : 1
PENDING : 2
SUCCESS : 3
```

It is `values()` with an **s**. `valueOf("failed")` throws `IllegalArgumentException`, because the capitals do not match.

### Comparing: `if`-`else` and `switch`

```java
if (s == Status.RUNNING)
    System.out.println("All good");
else if (s == Status.PENDING)
    System.out.println("Please wait");
else
    System.out.println("Done");
```

`==` is correct for enums, because only one object exists for each constant.

`switch` is cleaner. Inside it, you write `PENDING`, not `Status.PENDING`:

```java
String msg = switch (s) {
    case RUNNING -> "All good";
    case FAILED  -> "Try again";
    case PENDING -> "Please wait";
    case SUCCESS -> "Done";
};
```

This form needs no `default` when every constant is covered. If you add a constant later, the compiler reports the missing case.

### Enum with values, constructor, getter and setter

An enum is a special class, so it can have variables, constructors and methods. Each constant is an object of the enum:

```java
enum Laptop {
    MACBOOK(2000), XPS(2200), SURFACE, THINKPAD(1800);  // ; is needed here

    private int price;

    private Laptop() {             // used by SURFACE
        price = 500;
    }

    private Laptop(int price) {    // used by the others
        this.price = price;
    }

    public int getPrice() { return price; }

    public void setPrice(int price) { this.price = price; }
}
```

```java
System.out.println(Laptop.XPS.getPrice());      // 2200
Laptop.XPS.setPrice(2000);
System.out.println(Laptop.XPS.getPrice());      // 2000
System.out.println(Laptop.SURFACE.getPrice());  // 500
```

`MACBOOK(2000)` calls the constructor with 2000. Constructors run once for each constant, when the enum is first used.

**Why the constructor is private:** the list of constants is fixed, so nobody outside may create more. `new Laptop(900)` is an error. An enum constructor is private even if you do not write it, and `public` is an error.

**Should you use a setter?** It works, but the constant is shared by the whole program, so a change affects everyone. In real projects, make the variable `private final` and write only a getter.

### More about enums

- Every enum extends `java.lang.Enum`, so it cannot extend another class. It **can** implement interfaces.
- You cannot extend an enum.
- Do not store `ordinal()` in a database. Adding a constant in the middle changes the numbers. Store the name; in Hibernate this is `EnumType.STRING`.
- In C++, the closest is `enum class`, but it cannot have constructors or methods.

## 64. Annotations

An **annotation** gives extra information about code. This information is called **metadata** (data about data). It starts with `@`.

An annotation does not run by itself. The compiler, the JVM or a framework reads it and acts on it.

```java
class A {
    void showTheData() { System.out.println("in A"); }
}

class B extends A {
    @Override
    void showTheDta() { }  // error: does not override anything
}
```

Without `@Override`, the spelling mistake compiles, and `obj.showTheData()` silently runs the parent's version. With it, the compiler finds the mistake.

| Annotation | Tells |
|---|---|
| `@Override` | The compiler to check that this really overrides a method |
| `@Deprecated` | Other developers not to use this any more; the compiler warns them |
| `@FunctionalInterface` | The compiler to check for exactly one abstract method |
| `@SuppressWarnings("unchecked")` | The compiler to hide a certain warning |

Annotations can be used on classes, methods, variables and parameters. Some are read by the compiler, and others at runtime. **Spring Boot is built on runtime annotations**, such as `@RestController`, `@Autowired` and `@GetMapping("/home")`.

## 65. Marker Interface: Serialization

Section 61 lists the three types of interface: normal, functional (SAM) and marker. `Serializable` is the best-known **marker** interface. It has no methods. It only tells Java "objects of this class may be serialized".

| | Meaning |
|---|---|
| **Serialization** | Object → bytes, to save in a file or send over a network |
| **Deserialization** | Bytes → object |

```text
Student object ──serialize──→ bytes (file or network) ──deserialize──→ Student object
   (heap)                                                                  (new object)
```

Objects live in the heap and are lost when the program ends. Serialization is one way to keep them.

```java
import java.io.*;

class Student implements Serializable {
    private static final long serialVersionUID = 1L;  // version of the class
    String name;
    int marks;
    transient String password;                        // not saved

    Student(String name, int marks, String password) {
        this.name = name;
        this.marks = marks;
        this.password = password;
    }
}
```

```java
// save
try (ObjectOutputStream out = new ObjectOutputStream(new FileOutputStream("s.ser"))) {
    out.writeObject(new Student("Navin", 88, "secret"));
}

// read
try (ObjectInputStream in = new ObjectInputStream(new FileInputStream("s.ser"))) {
    Student s = (Student) in.readObject();
    System.out.println(s.name + " " + s.marks + " " + s.password);  // Navin 88 null
}
```

`main` needs `throws Exception` here, which is explained in section 68.

- Without `implements Serializable`, you get a `NotSerializableException`.
- `transient` and `static` variables are not saved.
- Never deserialize Java data from a source you do not trust. It can be used to attack the program.

In Spring Boot you will mostly convert objects to **JSON** instead. The idea is the same, but the result is text that any language can read.

### Lambda reminder

A lambda works only with a functional interface (section 62). With a single expression, you leave out both `{ }` and `return`:

```java
Add obj = (i, j) -> i + j;               // one expression: no return
Add obj2 = (i, j) -> { return i + j; };  // with { }: return is needed
```

You never write the return *type*. Java takes it from the interface.

## 66. Errors and Exceptions

### Three kinds of errors

| | When | Example | Who finds it |
|---|---|---|---|
| **Compile-time error** | While compiling | `System.out.Println()`, missing `;` | Compiler |
| **Runtime error** | While running | Dividing by zero, file not found | JVM; the program stops if you do not handle it |
| **Logical error** (bug) | While running | `2 + 2` gives 5 because of wrong logic | You, by testing; there is no message |

An **exception** is a problem at runtime that interrupts the normal flow. **Exception handling** deals with it so that the program can continue or stop cleanly.

### Normal and critical statements

- A **normal** statement is not expected to fail: `int i = 0;`
- A **critical** statement may fail: `int j = 18 / i;`, opening a file, connecting to a database.

Put critical statements in a `try` block.

```java
int i = 0;
int j = 18 / i;             // ArithmeticException: the program stops here
System.out.println("Bye");  // never runs
```

### `try` and `catch`

```java
int i = 0;
int j = 0;

try {
    j = 18 / i;                     // critical statement
    System.out.println("Result");   // skipped if the line above fails
} catch (Exception e) {
    System.out.println("Something went wrong: " + e);
}

System.out.println("Bye");          // runs
```

1. If nothing fails, `catch` is skipped.
2. If a line fails, Java creates an exception object and **skips the rest of `try`**.
3. The matching `catch` runs. `e` refers to the exception object.
4. The program continues after the `catch`. It does not go back into `try`.

| Code | Gives |
|---|---|
| `e.getMessage()` | `/ by zero` |
| `System.out.println(e)` | `java.lang.ArithmeticException: / by zero` |
| `e.printStackTrace()` | The message and the lines where it happened |

### Several `catch` blocks

```java
try {
    int j = 18 / i;
    System.out.println(nums[5]);
    System.out.println(str.length());
} catch (ArithmeticException e) {
    System.out.println("Cannot divide by zero");
} catch (ArrayIndexOutOfBoundsException e) {
    System.out.println("Stay in your limit");
} catch (Exception e) {               // everything else
    System.out.println("Something went wrong: " + e);
}
```

- Only **one** `catch` runs: the first that matches.
- Put the **child first and the parent last**. `Exception` first is an error, because the later blocks could never run.
- To treat two types the same way: `catch (ArithmeticException | NullPointerException e)`.

### `finally`

`finally` runs whether there is an exception or not, even if `try` has a `return`. Use it to close files and connections:

```java
try {
    // open and use a file
} catch (Exception e) {
    // handle
} finally {
    // close the file
}
```

A `try` needs at least one `catch` or a `finally`.

## 67. Exception Hierarchy

```text
Object
└── Throwable
    ├── Error                              do not handle
    │   ├── VirtualMachineError
    │   │   ├── OutOfMemoryError
    │   │   └── StackOverflowError
    │   ├── IOError
    │   └── ThreadDeath
    │
    └── Exception
        ├── RuntimeException               UNCHECKED
        │   ├── ArithmeticException
        │   ├── NullPointerException
        │   ├── ClassCastException
        │   ├── IndexOutOfBoundsException
        │   │   └── ArrayIndexOutOfBoundsException
        │   └── IllegalArgumentException
        │       └── NumberFormatException
        │
        ├── IOException                    CHECKED
        ├── SQLException                   CHECKED
        └── ClassNotFoundException         CHECKED
```

Every exception is a class, so it is an object at runtime. That is why `catch (Exception e)` catches all of its child types: a parent reference can hold a child object.

**Error vs exception:**

| | `Error` | `Exception` |
|---|---|---|
| Cause | Serious problem in the JVM or system | Problem in the program or its input |
| Example | Out of memory | Wrong input, missing file |
| Handle it? | Normally no; the program cannot recover | Yes |

**Checked vs unchecked:**

| | Checked | Unchecked |
|---|---|---|
| Parent | `Exception`, but not `RuntimeException` | `RuntimeException` (and `Error`) |
| Compiler | **Forces** you to handle or declare it | Does not force you |
| Cause | Usually outside your control: file, database, network | Usually a mistake in the code |
| Examples | `IOException`, `SQLException` | `ArithmeticException`, `NullPointerException` |

**Easy to get wrong:** both kinds happen at **runtime**. "Checked" means only that the *compiler checks* whether you handled it.

### Which package are they in?

| Package | Examples | Import needed |
|---|---|---|
| `java.lang` | `Exception`, `ArithmeticException`, `NullPointerException`, `ClassNotFoundException` | No, imported automatically |
| `java.io` | `IOException`, `FileNotFoundException` | Yes |
| `java.sql` | `SQLException` | Yes |

To see the source of `Exception`, hold **Ctrl** and click it in VS Code.

## 68. `throw` and `throws`

### `throw`: create an exception yourself

Sometimes Java sees no problem, but your program does:

```java
try {
    int j = 18 / 20;  // 0, no exception
    if (j == 0)
        throw new ArithmeticException("I don't want to print zero");
} catch (ArithmeticException e) {
    System.out.println(e.getMessage());  // I don't want to print zero
}
```

`throw` takes an exception **object**, so you write `new`.

### `throws`: pass the responsibility to the caller

```java
class A {
    void show() throws ClassNotFoundException {  // "I do not handle it"
        Class.forName("Calc");
    }
}
```

```java
A obj = new A();
try {
    obj.show();                                  // the caller must handle it
} catch (ClassNotFoundException e) {
    e.printStackTrace();
}
```

This is called **ducking** the exception. It helps when several methods have the same problem: each declares `throws`, and one caller handles them all.

```text
main()  ← handles it here
  ↑ passed up
show()  ← throws
  ↑ passed up
Class.forName()  ← the problem starts here
```

If `main` also says `throws`, nobody handles it and the program stops with an error message. Avoid this in real programs.

| | `throw` | `throws` |
|---|---|---|
| Does | Throws an exception now | Warns that a method may throw one |
| Where | Inside a method | In the method's declaration |
| Followed by | One object: `throw new X("...")` | Class names: `throws X, Y` |

An overriding method cannot declare new or broader checked exceptions than its parent's method.

## 69. Custom Exceptions

Create your own exception when the built-in ones do not describe your problem. Extend an exception class and pass the message to the parent's constructor:

```java
class LowBalanceException extends Exception {
    public LowBalanceException(String message) {
        super(message);   // lets getMessage() return it
    }
}
```

```java
class Account {
    private int balance = 100;

    void withdraw(int amount) throws LowBalanceException {
        if (amount > balance)
            throw new LowBalanceException("Balance is only " + balance);
        balance -= amount;
    }
}
```

```java
try {
    new Account().withdraw(500);
} catch (LowBalanceException e) {
    System.out.println(e.getMessage());  // Balance is only 100
}
```

| Extend | You get | Use when |
|---|---|---|
| `Exception` | Checked | The caller must be forced to handle it |
| `RuntimeException` | Unchecked | No `throws` is wanted everywhere |

Spring Boot projects mostly use `RuntimeException`, for example `class UserNotFoundException extends RuntimeException`, and handle them all in one place.

By convention, the name ends with `Exception`.

### Good habits

- Do not leave a `catch` block empty. The problem then disappears without any message.
- Catch specific types before using `Exception`.
- Do not use exceptions for normal logic. `if (i != 0)` is better than catching a division by zero.
- Be careful inside `catch`: an exception thrown there is **not** caught by the other `catch` blocks of the same `try`. In the course's repo (18.6), the `catch` block repeats `j = 18 / i`, so with `i = 0` the program still stops.

## 70. User Input

`System.out` prints to the screen. `System.in` reads from the keyboard. There are three ways to use it:

| Way | Reads | Use |
|---|---|---|
| `System.in.read()` | One byte | Only to understand how input works |
| `BufferedReader` | A whole line as text | Fast; large input |
| `Scanner` | Numbers, words and lines | Easiest; small programs |

### `System.in.read()`

It returns the **number (ASCII code)** of one character, not the character:

```java
int num = System.in.read();    // you type 5
System.out.println(num);       // 53, the code of '5'
System.out.println(num - 48);  // 5, because '0' is 48
```

If you type `57`, it reads only the `5`. It can also fail, so `main` needs `throws IOException`.

### `BufferedReader`

```java
import java.io.*;

public class Demo {
    public static void main(String[] args) throws IOException {
        InputStreamReader in = new InputStreamReader(System.in);
        BufferedReader br = new BufferedReader(in);

        System.out.println("Enter a number");
        int num = Integer.parseInt(br.readLine());
        System.out.println(num);

        br.close();
    }
}
```

```text
keyboard → System.in → InputStreamReader → BufferedReader → readLine()
            bytes        bytes → chars      stores many       one line as String
                                            chars at once
```

- `readLine()` always returns a `String`, so convert numbers with `Integer.parseInt()`.
- It returns `null` when there is no more input.
- It can also read files: `new BufferedReader(new FileReader("data.txt"))`.

### `Scanner`

```java
import java.util.Scanner;

Scanner sc = new Scanner(System.in);
int num = sc.nextInt();
```

| Method | Reads |
|---|---|
| `nextInt()`, `nextLong()`, `nextDouble()`, `nextBoolean()` | One value of that type |
| `next()` | One word (stops at a space) |
| `nextLine()` | The whole line, with spaces |
| `next().charAt(0)` | One character; there is no `nextChar()` |
| `hasNextInt()`, `hasNextLine()` | Whether more input exists |

A wrong type, such as `abc` for `nextInt()`, throws `InputMismatchException`.

### Reading different kinds of input

**Array** (`3`, then `10 20 30`):

```java
int n = sc.nextInt();
int[] nums = new int[n];
for (int i = 0; i < n; i++) {
    nums[i] = sc.nextInt();
}
```

**2D array** (`2 2`, then the rows):

```java
int rows = sc.nextInt();
int cols = sc.nextInt();
int[][] table = new int[rows][cols];
for (int i = 0; i < rows; i++)
    for (int j = 0; j < cols; j++)
        table[i][j] = sc.nextInt();
```

**Different types on different lines:**

```java
int age = sc.nextInt();
sc.nextLine();                  // remove the leftover Enter
String name = sc.nextLine();    // Navin Reddy
double marks = sc.nextDouble();
char grade = sc.next().charAt(0);
```

**Lines until the input ends:**

```java
while (sc.hasNextLine()) {
    String line = sc.nextLine();
    System.out.println(line);
}
```

On the keyboard, end the input with **Ctrl + Z** and Enter on Windows, or **Ctrl + D** on Linux and macOS.

**The same with `BufferedReader`:** read a line and split it.

```java
int n = Integer.parseInt(br.readLine().trim());
String[] parts = br.readLine().trim().split("\\s+");  // split at spaces
int[] nums = new int[n];
for (int i = 0; i < n; i++) {
    nums[i] = Integer.parseInt(parts[i]);
}
```

**Easy to get wrong:** `nextLine()` directly after `nextInt()` gives an **empty string**. `nextInt()` reads the number but leaves the Enter, and `nextLine()` reads that. Add one extra `sc.nextLine();`, as above. In C++, the same happens with `cin >>` followed by `getline`.

For competitive programming, `BufferedReader` is much faster than `Scanner` on large input.

## 71. Closing Resources

Files, database connections and network connections are **resources**. They must be closed after use. Otherwise, the program keeps holding them and can run out.

### With `finally`

Closing inside `try` is not safe, because an exception skips that line. `finally` always runs:

```java
BufferedReader br = null;
try {
    br = new BufferedReader(new InputStreamReader(System.in));
    int num = Integer.parseInt(br.readLine());
    System.out.println(num);
} finally {
    if (br != null) br.close();
}
```

### With try-with-resources (better)

Create the resource inside `try ( )`. Java closes it for you, even if there is an exception:

```java
try (BufferedReader br = new BufferedReader(new InputStreamReader(System.in))) {
    int num = Integer.parseInt(br.readLine());
    System.out.println(num);
} catch (NumberFormatException e) {
    System.out.println("Not a number");
}
```

- It is shorter, and you cannot forget to close.
- It works with any class that implements `AutoCloseable`, such as `BufferedReader`, `Scanner` and database connections.
- For several resources, separate them with `;`.
- The resource is closed **before** `catch` and `finally` run.

Closing a `Scanner` or `BufferedReader` on `System.in` also closes `System.in`. After that, you cannot read from the keyboard again, so close it only at the end of the program.

## 72. Threads

A **thread** is the smallest unit of work that can run independently. Using several threads at the same time is **multithreading**.

```text
 App 1     App 2     App 3         software (SW)
──────────────────────────
     Operating system              scheduler decides which thread runs
──────────────────────────
  Hardware: CPU  +  RAM            CPU runs threads; RAM holds data
```

| | Meaning |
|---|---|
| **Process** | A running program with its own memory |
| **Thread** | A task inside a process; threads of one process **share the heap** |
| **Core** | Part of the CPU that runs threads |
| **Scheduler** | Part of the OS that decides which thread runs, and when |

A CPU with 2 cores normally runs 2 threads at the same instant (some CPUs run 2 per core). With more threads, the scheduler switches between them so fast that they seem to run together. This is **time sharing**.

**Examples:** a browser downloads a file while you scroll. A Spring Boot web server normally uses a separate thread for each request, so one slow user does not block the others.

Every Java program already has one thread, called **main**.

### Creating a thread by extending `Thread`

A normal object's methods run one after another:

```java
obj1.show();  // finishes completely
obj2.show();  // then this starts
```

To run them together:

1. Extend `Thread`.
2. Put the work in a method called `run()`.
3. Call `start()`.

```java
class A extends Thread {
    @Override
    public void run() {
        for (int i = 1; i <= 100; i++) System.out.println("Hi");
    }
}

class B extends Thread {
    @Override
    public void run() {
        for (int i = 1; i <= 100; i++) System.out.println("Hello");
    }
}

public class Demo {
    public static void main(String[] args) {
        A obj1 = new A();
        B obj2 = new B();
        obj1.start();
        obj2.start();
    }
}
```

```text
main ──┬── start() → thread 1: run() → Hi Hi Hi ...
       └── start() → thread 2: run() → Hello Hello ...
```

The output is mixed and can change every time, because the scheduler decides the order.

**Easy to get wrong:**

- Call `start()`, not `run()`. `obj1.run()` is a normal method call in the current thread, so nothing runs in parallel.
- A thread can be started only once. A second `start()` throws `IllegalThreadStateException`.

## 73. Thread Priority, `sleep()` and States

### Priority

| | Value |
|---|---|
| `Thread.MIN_PRIORITY` | 1 |
| `Thread.NORM_PRIORITY` (normal starting value) | 5 |
| `Thread.MAX_PRIORITY` | 10 |

```java
System.out.println(obj1.getPriority());  // 5
obj2.setPriority(Thread.MAX_PRIORITY);
```

Priority is only a **suggestion** to the scheduler. It does not guarantee the order, so never depend on it.

### `Thread.sleep()`

Pauses the current thread for a time in milliseconds:

```java
public void run() {
    for (int i = 1; i <= 5; i++) {
        System.out.println("Hi");
        try {
            Thread.sleep(10);
        } catch (InterruptedException e) {
            e.printStackTrace();
        }
    }
}
```

- `InterruptedException` is **checked**, so you must handle it.
- `run()` cannot say `throws InterruptedException`, because `Thread`'s `run()` does not declare it. Use `try`-`catch` inside `run()`.
- The thread sleeps for *at least* this time. It is not exact.

### `join()`

`t1.join()` makes the current thread wait until `t1` finishes. Use it when `main` needs the result:

```java
t1.start();
t2.start();
t1.join();
t2.join();
System.out.println("Both finished");
```

### Thread states

```text
         start()           scheduler picks it
  New ───────────→ Runnable ⇄ Running ──────→ Dead
                      ↑          │       run() ends
                      │          │ sleep(), wait(), join()
                      └─ Waiting ←┘
              time over or notify()
```

In code, `getState()` uses slightly different names: `NEW`, `RUNNABLE` (includes running), `BLOCKED`, `WAITING`, `TIMED_WAITING` and `TERMINATED`.

| State | Meaning | How it gets there |
|---|---|---|
| **New** | Object created, not started | `new Thread(...)` |
| **Runnable** | Ready, waiting for the CPU | `start()` |
| **Running** | The CPU is running it | The scheduler picks it, then `run()` runs |
| **Waiting** | Paused | `sleep()`, `wait()`, `join()` |
| **Dead** | Finished; cannot be started again | `run()` ends |

| | `sleep()` | `wait()` |
|---|---|---|
| Wakes up | When the time is over | When another thread calls `notify()` |
| Belongs to | `Thread` class | Every object (from `Object`) |
| Gives up the lock | No | Yes |
| Where | Anywhere | Only inside `synchronized` code |

Section 75 has an example of `wait()` and `notify()`.

The lecture diagram and repo also show `stop()` leading to Dead. Do not use it: it is unsafe, and in current Java versions it only throws an exception. Let `run()` finish instead.

## 74. `Runnable`

If a class already extends another class, it cannot extend `Thread` too, because Java allows only one parent class. The solution is the `Runnable` **interface**:

```java
class A extends Z implements Runnable {
    @Override
    public void run() {
        System.out.println("Hi");
    }
}
```

`Runnable` has only `run()`. It has **no `start()`**, so you give the object to a `Thread`:

```java
Runnable obj1 = new A();
Thread t1 = new Thread(obj1);
t1.start();    // obj1.start() is an error
```

### With a lambda

`Runnable` has exactly one abstract method, so it is a functional interface:

```java
Runnable obj1 = () -> {
    for (int i = 1; i <= 5; i++) System.out.println("Hi");
};

new Thread(obj1).start();
```

| | `extends Thread` | `implements Runnable` |
|---|---|---|
| Can extend another class | No | Yes |
| Has `start()` | Yes | No; needs a `Thread` |
| Works with a lambda | No | Yes |
| Idea | The object *is* a thread | The object is *work* for a thread |

Prefer `Runnable`. Real projects usually give the work to a ready-made group of threads (a **thread pool**, `ExecutorService`) instead of creating each `Thread`.

## 75. Race Condition and `synchronized`

**Mutation** means changing data. An object is **thread-safe** if it works correctly when several threads use it at the same time.

### The problem

Two threads each increase the same counter 100,000 times:

```java
class Counter {
    int count;
    void increment() { count++; }
}

public class Demo {
    public static void main(String[] args) throws InterruptedException {
        Counter c = new Counter();

        Runnable work = () -> {
            for (int i = 1; i <= 100000; i++) c.increment();
        };

        Thread t1 = new Thread(work);
        Thread t2 = new Thread(work);
        t1.start();
        t2.start();
        t1.join();
        t2.join();

        System.out.println(c.count);
    }
}
```

We expect 200,000. Four runs on this computer gave **146785, 181411, 200000 and 200000**. The result is different each time.

### Why the count is too low

`count++` looks like one step, but it is three: **read**, **add**, **write**. If both threads read the same value, one increase is lost:

```text
count = 5
Thread 1: read 5
Thread 2: read 5          ← before Thread 1 has written
Thread 1: 5 + 1, write 6
Thread 2: 5 + 1, write 6
count = 6, but it should be 7
```

This is a **race condition**: the result depends on which thread is faster. It does not fail every time, which makes it hard to find.

### The solution: `synchronized`

```java
class Counter {
    int count;
    synchronized void increment() { count++; }
}
```

Only **one thread at a time** can run a `synchronized` method on the same object. The other thread waits. The result is now always 200,000.

Every object has a **lock**. A thread takes the lock when it enters the method and gives it back when it leaves.

- The lock belongs to the **object**. Two different `Counter` objects do not block each other.
- It makes the program slower, because threads wait. Use it only where shared data changes.
- For a simple counter, `AtomicInteger` is a good choice: `count.incrementAndGet()`.

### `wait()` and `notify()`

These let one thread wait until another has something ready:

```java
class Box {
    private boolean ready;

    synchronized void take() throws InterruptedException {
        while (!ready) wait();        // give up the lock and wait
        System.out.println("got it");
    }

    synchronized void put() {
        ready = true;
        notify();                     // wake up one waiting thread
    }
}
```

`notifyAll()` wakes up all waiting threads. Use `while` and not `if`, because the thread must check again after it wakes up. Modern code usually uses ready-made classes such as `BlockingQueue` instead.

### How to stay thread-safe

| Way | Example |
|---|---|
| Do not share data | Local variables: each thread has its own stack |
| Share only data that never changes | Immutable objects such as `String` |
| Control access to data that changes | `synchronized`, `AtomicInteger` |

`StringBuffer` is thread-safe because its methods are synchronized. `StringBuilder` is not (section 39).

**Important for Spring Boot:** normally one controller or service object is shared by all requests, and so by many threads. Do not store data of one user in its instance variables.

## 76. Collections

An array has a fixed size. **Collections** are ready-made classes for storing groups of objects that can grow and shrink. Each one is based on a **data structure**, which is a way to organise data.

### Three similar names

| Name | What it is |
|---|---|
| **Collection API** | The whole concept: all the interfaces and classes together |
| **`Collection`** | An **interface**; the parent of `List`, `Queue` and `Set` |
| **`Collections`** | A **class** with helper methods, such as `Collections.sort()` |

They are in the `java.util` package, so you need an import.

### Hierarchy

```text
Iterable
└── Collection (interface)                     Map (interface, separate)
    ├── List    → ArrayList, LinkedList        ├── HashMap
    ├── Queue   → PriorityQueue                ├── LinkedHashMap
    │   └── Deque → ArrayDeque, LinkedList     ├── TreeMap
    └── Set     → HashSet, LinkedHashSet,      └── Hashtable
                  TreeSet
```

`Map` is part of the Collection API but does **not** extend `Collection`, because it stores pairs and not single values.

### Which one to use

| | Order | Duplicates | Use when |
|---|---|---|---|
| **List** | Order of adding, with an index | Allowed | Position matters |
| **Set** | Depends on the class | **Not allowed** | Values must be unique |
| **Queue** | Usually first in, first out | Allowed | Processing in turn |
| **Map** | Depends on the class | Keys: no; values: yes | Finding a value by its key |

| C++ | Java |
|---|---|
| `vector` | `ArrayList` |
| `list` | `LinkedList` |
| `unordered_set` / `set` | `HashSet` / `TreeSet` |
| `unordered_map` / `map` | `HashMap` / `TreeMap` |
| `queue`, `stack`, `deque` | `ArrayDeque` |
| `priority_queue` (largest first) | `PriorityQueue` (**smallest** first) |

### Collections store objects, not primitives

```java
Collection nums = new ArrayList();  // raw type: works, but gives a warning
nums.add(6);                        // autoboxed to an Integer object
nums.add("5");                      // also accepted: dangerous

for (Object n : nums) {
    int num = (Integer) n;          // ClassCastException at "5", at runtime
}
```

Without a type, every element is treated as an `Object`.

### Generics: give the type

Write the type in `< >` to remove the warning and the casting:

```java
Collection<Integer> nums = new ArrayList<>();
nums.add(6);
nums.add("5");            // compile error: String cannot be converted to Integer

for (int n : nums) {      // no cast needed
    System.out.println(n * 2);
}
```

This is called **generics**. It moves the mistake from runtime to compile time. Use the wrapper class: `<Integer>`, not `<int>`. The right side can be just `<>` (the **diamond operator**).

### Does a `Collection` have an index?

**The reference type decides.** `ArrayList` has indexes, but the `Collection` interface has no `get()`, because sets have no index:

```java
Collection<Integer> a = new ArrayList<>();
a.get(0);    // error: cannot find symbol

List<Integer> b = new ArrayList<>();
b.add(6);
b.get(0);    // works
```

This is the rule from section 54: the reference type decides what you can call. Use `List` when you need an index.

### Methods of every `Collection`

| Method | Meaning |
|---|---|
| `add(x)` | Adds |
| `remove(x)` | Removes |
| `contains(x)` | Is it there? |
| `size()` | Number of elements |
| `isEmpty()` | Is it empty? |
| `clear()` | Removes everything |
| `addAll(other)` | Adds all from another collection |

Printing a collection shows its values: `[6, 5, 8, 2]`.

## 77. `List`

A **List** keeps the order of adding, has an **index** and allows duplicates.

```java
List<Integer> nums = new ArrayList<>();
nums.add(6);
nums.add(5);
nums.add(8);
nums.add(2);
System.out.println(nums.get(2));      // 8
System.out.println(nums.indexOf(2));  // 3: the value 2 is at index 3
```

| Method | Meaning |
|---|---|
| `get(i)` | Value at index `i` |
| `set(i, x)` | Replaces the value at index `i` |
| `add(i, x)` | Inserts at index `i` and shifts the rest |
| `remove(i)` | Removes at index `i` |
| `indexOf(x)` | First index of `x`, or -1 |

An invalid index throws `IndexOutOfBoundsException`.

| | `ArrayList` | `LinkedList` |
|---|---|---|
| Based on | Array that grows | Nodes linked to each other |
| `get(i)` | Fast | Slow: walks through the nodes |
| Add or remove at the start | Slow: shifts everything | Fast |
| Use | Almost always | Rarely |

**Easy to get wrong:** in a `List<Integer>`, `nums.remove(1)` removes at **index** 1. To remove the **value** 1, write `nums.remove(Integer.valueOf(1))`.

`List.of(1, 2, 3)` creates a list that cannot be changed. Adding to it throws `UnsupportedOperationException`.

**Why `List<Integer> nums = new ArrayList<>()` and not `ArrayList<Integer> nums`?** You can change the class later without changing the rest of the code. This is the loose coupling from section 61.

## 78. `Set`

A **Set** stores only unique values and has no index.

```java
Set<Integer> nums = new HashSet<>();
nums.add(62);
nums.add(54);
nums.add(82);
nums.add(21);
nums.add(54);              // ignored; add() returns false
System.out.println(nums);  // 4 values, in no particular order
```

| | Order | Speed | Based on |
|---|---|---|---|
| `HashSet` | No guaranteed order | Fastest: about O(1) | Hash table |
| `LinkedHashSet` | Order of adding: `[62, 54, 82, 21]` | Almost as fast | Hash table + linked list |
| `TreeSet` | **Sorted**: `[21, 54, 62, 82]` | O(log n) | Red-black tree |

`HashSet` finds duplicates with `hashCode()` and `equals()`. For your own classes, override both (section 56).

To remove duplicates from a list: `new ArrayList<>(new LinkedHashSet<>(list))`.

### Iterator

An **iterator** goes through a collection one value at a time. It works for every `Collection`, with or without an index:

```java
Iterator<Integer> values = nums.iterator();
while (values.hasNext()) {
    System.out.println(values.next());
}
```

`for (int n : nums)` uses an iterator internally, and is shorter. `Collection` gets this from its parent, `Iterable`.

**Easy to get wrong:** removing from a collection inside a for-each loop usually throws `ConcurrentModificationException`. Use one of these:

```java
values.remove();               // after values.next(), inside the while loop
nums.removeIf(n -> n > 60);    // shorter
```

## 79. `Queue` and `Deque`

A **Queue** handles values in turn: first in, first out (FIFO).

```java
Queue<Integer> q = new ArrayDeque<>();
q.offer(1);                    // add at the end
q.offer(2);
System.out.println(q.peek());  // 1: look at the first
System.out.println(q.poll());  // 1: take the first out
```

A **Deque** (double-ended queue, say "deck") can add and remove at both ends. It also works as a **stack** (last in, first out):

```java
Deque<Integer> stack = new ArrayDeque<>();
stack.push(1);
stack.push(2);
System.out.println(stack.pop());  // 2
```

A `PriorityQueue` always gives the **smallest** value first. For the largest first, use `new PriorityQueue<>(Comparator.reverseOrder())`.

## 80. `Map`

A **Map** stores **key and value** pairs. You find a value by its key, as in a phone book.

```java
Map<String, Integer> students = new HashMap<>();
students.put("Navin", 56);
students.put("Harsh", 23);
students.put("Sushil", 67);
students.put("Harsh", 45);                  // same key: replaces 23

System.out.println(students.get("Harsh"));  // 45
System.out.println(students.size());        // 3
```

- **Keys are unique**: they behave like a `Set`. Values can repeat.
- You add with **`put()`**, not `add()`.
- The methods are the same for all types. Only `<Key, Value>` changes, such as `Map<Integer, Student>`.

| Method | Meaning |
|---|---|
| `put(k, v)` | Adds, or replaces the value if the key exists |
| `putIfAbsent(k, v)` | Adds only if the key is not there |
| `get(k)` | Value, or `null` if the key is missing |
| `getOrDefault(k, d)` | Value, or `d` if the key is missing |
| `containsKey(k)` | Is the key there? |
| `remove(k)` | Removes the pair |
| `size()` | Number of pairs |
| `keySet()` | All keys, as a `Set` |
| `values()` | All values |
| `entrySet()` | All pairs |

### Going through a map

```java
for (String key : students.keySet()) {
    System.out.println(key + " : " + students.get(key));
}

for (Map.Entry<String, Integer> e : students.entrySet()) {  // avoids a second lookup
    System.out.println(e.getKey() + " : " + e.getValue());
}
```

### Counting, a common use

```java
Map<Character, Integer> count = new HashMap<>();
for (char c : "banana".toCharArray()) {
    count.put(c, count.getOrDefault(c, 0) + 1);
}
System.out.println(count);  // a = 3, b = 1, n = 2
```

### Types of map

| | Key order | `null` key | Notes |
|---|---|---|---|
| `HashMap` | No guaranteed order | One allowed | The normal choice |
| `LinkedHashMap` | Order of adding | One allowed | |
| `TreeMap` | **Sorted by key** | Not allowed, with normal sorting | O(log n) |
| `Hashtable` | No guaranteed order | Not allowed | Old; synchronized |

For several threads, use `ConcurrentHashMap` instead of `Hashtable`.

**Easy to get wrong:** `int x = map.get("missing");` throws a `NullPointerException`, because `null` cannot be unboxed. Use `getOrDefault()`. Unlike C++, reading a missing key does not add it.

## 81. Sorting: `Comparator` and `Comparable`

```java
List<Integer> nums = new ArrayList<>(List.of(43, 31, 72, 29));
Collections.sort(nums);
System.out.println(nums);  // [29, 31, 43, 72]
```

`nums.sort(null)` does the same. For your own order, use a `Comparator`.

### `Comparator`: your own sorting logic

Its method `compare(i, j)` returns an `int`:

| Returns | Meaning |
|---|---|
| Negative | `i` comes first |
| 0 | Equal |
| Positive | `j` comes first |

Sort by the last digit:

```java
Comparator<Integer> com = new Comparator<>() {
    @Override
    public int compare(Integer i, Integer j) {
        return Integer.compare(i % 10, j % 10);
    }
};
Collections.sort(nums, com);
System.out.println(nums);  // [31, 72, 43, 29]
```

`Comparator` is a functional interface, so a lambda works:

```java
Comparator<Integer> com = (i, j) -> Integer.compare(i % 10, j % 10);
```

### Sorting your own objects

```java
List<Student> studs = new ArrayList<>();
// ... add students
Collections.sort(studs);  // error: Java does not know how to compare students
```

**Way 1: `Comparable`.** The class itself defines its natural order:

```java
class Student implements Comparable<Student> {
    int age;
    String name;

    Student(int age, String name) {
        this.age = age;
        this.name = name;
    }

    @Override
    public int compareTo(Student that) {
        return Integer.compare(this.age, that.age);
    }
}
```

Now `Collections.sort(studs)` sorts by age.

**Way 2: `Comparator`.** The logic is outside the class, so you can have several orders:

```java
studs.sort((a, b) -> a.name.compareTo(b.name));              // by name
studs.sort(Comparator.comparing(s -> s.age));                // by age, shorter
studs.sort(Comparator.comparing((Student s) -> s.age).reversed());  // oldest first
```

| | `Comparable` | `Comparator` |
|---|---|---|
| Meaning | "I can compare myself" | "I compare two others" |
| Method | `compareTo(that)` | `compare(a, b)` |
| Package | `java.lang` | `java.util` |
| Where | Inside the class | Outside the class |
| How many orders | One | Many |
| Use | `Collections.sort(list)` | `Collections.sort(list, com)` |

**Easy to get wrong:**

- The course's repo writes `i.age > j.age ? 1 : -1`, which never returns 0 for equal values. This breaks the rules of `compare()` and can cause errors on larger lists. Use `Integer.compare()`.
- Do not write `return i - j;`. Very large and very negative numbers overflow and sort wrongly.
- The repo's `CompareTo` has a capital `C`, so it would not implement the interface. The name is `compareTo`.
- In C++, the comparison function returns `true` or `false`. In Java, it returns an `int`.

## 82. `forEach()` and the `Consumer` Interface

There are several ways to print a list:

```java
List<Integer> nums = Arrays.asList(4, 5, 7, 3, 2, 6);

for (int i = 0; i < nums.size(); i++) System.out.println(nums.get(i));  // normal for
for (int n : nums) System.out.println(n);                               // enhanced for
nums.forEach(n -> System.out.println(n));                               // forEach method
```

`forEach()` gives each value to the code you pass in.

### From interface to lambda

`forEach()` needs an object of `Consumer`. This is a functional interface from `java.util.function`:

```java
public interface Consumer<T> {
    void accept(T t);      // takes a value, returns nothing
}
```

**Step 1: write a class that implements it**

```java
class PrintConsumer implements Consumer<Integer> {
    @Override
    public void accept(Integer n) {
        System.out.println(n);
    }
}

nums.forEach(new PrintConsumer());
```

**Step 2: anonymous inner class**, because the class is used only once

```java
Consumer<Integer> con = new Consumer<Integer>() {
    @Override
    public void accept(Integer n) {
        System.out.println(n);
    }
};
nums.forEach(con);
```

**Step 3: lambda**, because there is only one abstract method

```java
Consumer<Integer> con = (Integer n) -> { System.out.println(n); };
```

**Step 4: shorter lambda**, because Java knows the type

```java
Consumer<Integer> con = n -> System.out.println(n);
```

**Step 5: pass it directly**

```java
nums.forEach(n -> System.out.println(n));
```

**Step 6: method reference** (section 86)

```java
nums.forEach(System.out::println);
```

All six do the same thing. The same path works for every functional interface below.

## 83. Stream API

**Task:** take the even numbers, double them and add them up.

```java
int sum = 0;
for (int n : nums) {
    if (n % 2 == 0) {
        sum = sum + n * 2;
    }
}
System.out.println(sum);  // 24
```

With a stream, you say *what* you want, not how to loop:

```java
int result = nums.stream()
                 .filter(n -> n % 2 == 0)
                 .map(n -> n * 2)
                 .reduce(0, (c, e) -> c + e);
System.out.println(result);  // 24
```

```text
nums      4  5  7  3  2  6
            │ filter: keep even numbers
          4           2  6
            │ map: double each one
          8           4  12
            │ reduce: combine into one
          24
```

### What a stream is

- `Stream` is an **interface** in `java.util.stream`. You get an object of it with `nums.stream()`.
- A stream does not store data. It is a flow of values from the collection.
- It **does not change the original list**. `nums` is still `[4, 5, 7, 3, 2, 6]`.
- It can be used **only once**:

```java
Stream<Integer> s1 = nums.stream();
s1.forEach(n -> System.out.println(n));  // works
s1.forEach(n -> System.out.println(n));  // IllegalStateException: stream has
                                         // already been operated upon or closed
```

Call `nums.stream()` again to get a new one.

### One step at a time

Each method returns a new stream, so these are the same:

```java
Stream<Integer> s1 = nums.stream();
Stream<Integer> s2 = s1.filter(n -> n % 2 == 0);
Stream<Integer> s3 = s2.map(n -> n * 2);
int result = s3.reduce(0, (c, e) -> c + e);
```

Calling them in one chain is called **method chaining**.

### Two kinds of operations

| | Intermediate | Terminal |
|---|---|---|
| Returns | Another stream | A result, or nothing |
| Examples | `filter`, `map`, `sorted`, `distinct`, `limit` | `forEach`, `reduce`, `count`, `toList`, `findFirst` |
| How many | Any number | One, at the end |

Streams are **lazy**: nothing runs until there is a terminal operation.

```java
nums.stream().filter(n -> { System.out.println("checking"); return true; });
// prints nothing
```

## 84. `filter`, `map`, `reduce` and Others

| Method | Needs | Its method | Does |
|---|---|---|---|
| `forEach` | `Consumer<T>` | `void accept(T t)` | Uses each value |
| `filter` | `Predicate<T>` | `boolean test(T t)` | Keeps values that give `true` |
| `map` | `Function<T, R>` | `R apply(T t)` | Changes each value |
| `reduce` | `BinaryOperator<T>` | `T apply(T a, T b)` | Combines all values into one |

All are functional interfaces, so each can be a lambda.

### `filter` and `Predicate`

A **predicate** answers yes or no for each value.

```java
// 1. Anonymous inner class
Predicate<Integer> p = new Predicate<Integer>() {
    @Override
    public boolean test(Integer n) {
        if (n % 2 == 0)
            return true;
        else
            return false;
    }
};

// 2. The condition is already true or false
        return n % 2 == 0;

// 3. Lambda
Predicate<Integer> p = n -> n % 2 == 0;

// 4. Pass it directly
nums.stream().filter(n -> n % 2 == 0)   // 4, 2, 6
```

### `map` and `Function`

`Function<Integer, Integer>` means: takes an `Integer`, returns an `Integer`.

```java
// 1. Anonymous inner class
Function<Integer, Integer> fun = new Function<Integer, Integer>() {
    @Override
    public Integer apply(Integer n) {
        return n * 2;
    }
};

// 2. Lambda
Function<Integer, Integer> fun = n -> n * 2;

// 3. Pass it directly
nums.stream().map(n -> n * 2)   // 8, 10, 14, 6, 4, 12
```

The result can have a different type: `students.stream().map(s -> s.getName())` turns students into names.

This `map()` has nothing to do with the `Map` collection.

### `reduce` and `BinaryOperator`

`reduce` combines all values into one. `c` is the result so far (carry) and `e` is the next element.

```java
// 1. Anonymous inner class
BinaryOperator<Integer> op = new BinaryOperator<Integer>() {
    @Override
    public Integer apply(Integer c, Integer e) {
        return c + e;
    }
};

// 2. Lambda
BinaryOperator<Integer> op = (c, e) -> c + e;

// 3. Pass it directly
.reduce(0, (c, e) -> c + e)

// 4. Method reference
.reduce(0, Integer::sum)
```

For the values 8, 4, 12:

| Step | `c` | `e` | `c + e` |
|---|---|---|---|
| Start | 0 | 8 | 8 |
| 2 | 8 | 4 | 12 |
| 3 | 12 | 12 | **24** |

The first `0` is the starting value (**identity**). It is also the result if the stream is empty. For multiplication, use `1`.

Without a starting value, `reduce` returns an `Optional` (section 85), because there may be no values.

### Other useful methods

| Method | Does |
|---|---|
| `sorted()` | Sorts; also accepts a `Comparator` |
| `distinct()` | Removes duplicates |
| `limit(n)` / `skip(n)` | First `n` values / without the first `n` |
| `count()` | Number of values |
| `toList()` | Puts the result into a list that cannot be changed (Java 16+) |
| `collect(Collectors.toSet())` | Puts the result into a set |
| `findFirst()` | First value, as an `Optional` |
| `anyMatch(p)` / `allMatch(p)` | Does any / does every value match? |

### `mapToInt`

A normal `Stream<Integer>` has no `sum()`. `mapToInt` gives an `IntStream`, which has number methods and avoids boxing:

```java
int total = nums.stream().mapToInt(n -> n).sum();                      // 27
double avg = nums.stream().mapToInt(n -> n).average().orElse(0);       // 4.5
int max = nums.stream().mapToInt(n -> n).max().orElse(0);              // 7
```

### `parallelStream()`

It splits the work between several threads, which run on different CPU cores:

```java
nums.parallelStream().map(n -> slowWork(n)).toList();
```

**Measuring the time:**

```java
long start = System.currentTimeMillis();
// work
long end = System.currentTimeMillis();
System.out.println((end - start) + " ms");
```

`System.currentTimeMillis()` gives the milliseconds since the **Unix epoch**: 1 January 1970, 00:00 UTC. Computers commonly count time from this moment. For exact measurements of a duration, `System.nanoTime()` is better.

A test on this computer (16 logical processors) with 10,000 values, waiting 1 ms or more for each:

| | Time |
|---|---|
| `stream()` | 13,456 ms |
| `parallelStream()` | 710 ms |

**Parallel is not always faster.** Splitting the work costs time too, so small or simple tasks gain nothing.

- Use it for a lot of data or slow work on each value.
- The order of `forEach()` is not fixed: one run printed `3 7 5 4 6 2`. Use `forEachOrdered()` if order matters.
- Do not change shared variables inside it. That causes a race condition (section 75).

**Easy to get wrong:** a lambda cannot change a local variable from outside, so `nums.forEach(n -> sum += n)` is an error. Use `reduce()` or `sum()`.

## 85. `Optional`

`Optional` is a box that contains a value or is empty. It helps to avoid a `NullPointerException`, because the type tells you that a value may be missing.

```java
List<String> names = Arrays.asList("Navin", "Laxmi", "John", "Kishor");

Optional<String> name = names.stream()
                             .filter(s -> s.contains("x"))
                             .findFirst();
System.out.println(name);  // Optional[Laxmi]
```

If nothing matches, you get `Optional.empty` and not `null`.

| Method | If there is a value | If it is empty |
|---|---|---|
| `orElse("Not found")` | The value | `"Not found"` |
| `get()` | The value | `NoSuchElementException` |
| `isPresent()` | `true` | `false` |
| `ifPresent(n -> ...)` | Runs the code | Does nothing |
| `orElseThrow(() -> new X())` | The value | Throws your exception |
| `map(s -> s.toUpperCase())` | Changed value, in an `Optional` | Stays empty |

`orElse()` is the most common:

```java
String result = names.stream()
                     .filter(s -> s.contains("z"))
                     .findFirst()
                     .orElse("Not found");
```

Avoid `get()` without checking first. It only replaces one exception with another.

| Create with | When |
|---|---|
| `Optional.of(x)` | `x` is never `null`; otherwise it throws an exception |
| `Optional.ofNullable(x)` | `x` may be `null` |
| `Optional.empty()` | No value |

Use `Optional` as a **return type**, not for variables of a class or parameters. In Spring Data JPA, `findById(id)` returns an `Optional`, so you will often write `.orElseThrow(...)`.

## 86. Method and Constructor References

If a lambda only calls one existing method, you can write its name with `::`. There are no brackets, because you are not calling it. You are telling Java which method to use.

### Method reference

```java
List<String> names = Arrays.asList("Navin", "Laxmi", "John");

// 1. Lambda
List<String> upper = names.stream().map(name -> name.toUpperCase()).toList();

// 2. Method reference
List<String> upper = names.stream().map(String::toUpperCase).toList();

upper.forEach(System.out::println);  // NAVIN, LAXMI, JOHN
```

| Kind | Lambda | Reference |
|---|---|---|
| Static method | `(a, b) -> Integer.sum(a, b)` | `Integer::sum` |
| Method of a certain object | `n -> System.out.println(n)` | `System.out::println` |
| Method of each value | `s -> s.toUpperCase()` | `String::toUpperCase` |
| Constructor | `n -> new Student(n)` | `Student::new` |

It does not work if the lambda does more, such as `n -> n * 2` or `n -> System.out.println("Hi " + n)`.

### Constructor reference

Create a `Student` from each name:

```java
class Student {
    String name;
    Student(String name) { this.name = name; }
}
```

```java
// 1. Loop
List<Student> students = new ArrayList<>();
for (String name : names) {
    students.add(new Student(name));
}

// 2. Stream with a lambda
List<Student> students = names.stream()
                              .map(name -> new Student(name))
                              .toList();

// 3. Constructor reference
List<Student> students = names.stream()
                              .map(Student::new)
                              .toList();
```

Java chooses the constructor that fits. Here `map` gives one `String`, so it uses `Student(String name)`. If there is no such constructor, you get a compile error.

In Spring Boot, this is common for changing one type of object to another: `users.stream().map(UserDto::new).toList()`.

## 87. `var`: Local Variable Type Inference (LVTI)

Since Java 10, you can write `var` instead of the type of a **local variable**. The compiler works out (**infers**) the type from the value.

```java
int num = 8;       // you write the type
var num = 8;       // the compiler finds int

ArrayList<Integer> nums = new ArrayList<Integer>();
var nums = new ArrayList<Integer>();   // less repetition
```

### Java is still statically typed

In a **statically typed** language, every variable has a fixed type at compile time. `var` does not change that:

```java
var num = 8;       // num is an int from now on
num = "Navin";     // error: String cannot be converted to int
```

This is different from JavaScript's `var`, where the type can change. It is like `auto` in C++.

### Where it works

| Code | Works? | Reason |
|---|---|---|
| `var x = 5;` in a method | Yes | Local variable with a value |
| `for (var n : nums)` | Yes | Local variable |
| `var x;` | No | No value to infer from |
| `var x = null;` | No | `null` has no useful type |
| `var x = {1, 2};` | No | Use `new int[]{1, 2}` |
| `var x = () -> 5;` | No | A lambda needs to know its interface |
| Instance variable | No | Only for local variables |
| Method parameter or return type | No | Only for local variables |

### `var` as a name

```java
int var = 5;       // works: a variable can be named var
class var { }      // error: a class cannot
```

`var` is not a full keyword. Java kept it allowed as a variable name so that old code still compiles. Do not use it as a name in new code.

**When to use it:** when the type is clear from the right side, such as `var list = new ArrayList<String>();`. Avoid it when the type is not clear, such as `var result = process();`.

**Easy to get wrong:** `var list = new ArrayList<>();` gives an `ArrayList<Object>`. Put the type in the `< >`.

## 88. Sealed Classes

With `final`, **nobody** can extend a class. Without it, **everybody** can. A **sealed** class (Java 17) is in between: only the classes you list can extend it.

```java
sealed class Vehicle permits Car, Bike {
}

final class Car extends Vehicle {       // nobody can extend Car
}

non-sealed class Bike extends Vehicle { // anybody can extend Bike
}

class SportsBike extends Bike {         // works
}

class Donkey extends Vehicle {          // error: not in the permits list
}
```

```text
Vehicle (sealed)
├── Car   (final)        closed
└── Bike  (non-sealed)   open again
    └── SportsBike
```

### Every permitted subclass must choose one

| Modifier | Meaning |
|---|---|
| `final` | Cannot be extended |
| `sealed` | Can be extended, but only by its own `permits` list |
| `non-sealed` | Can be extended by anyone |

Without one of these, you get the error `sealed, non-sealed or final modifiers expected`.

### Rules

- Every class in `permits` must really extend the sealed class directly.
- They must be in the same package, or in the same module if you use modules.
- If all the subclasses are in the same file, you can leave out `permits`.

### With `extends` and `implements`

A sealed class can still extend a class and implement interfaces. `permits` comes **last**:

```java
sealed class A extends Thread implements Cloneable permits B, C {
}
non-sealed class B extends A { }
final class C extends A { }
```

`Thread` and `Cloneable` are only examples here. `Cloneable` is a marker interface that allows objects to be copied with `clone()`.

### Sealed interfaces

```java
sealed interface X permits Y {
}

non-sealed interface Y extends X {
}
```

An interface can be `sealed` or `non-sealed` but **not `final`**, because an interface exists to be implemented. A class or record that implements a sealed interface must be listed in `permits` too.

### Why it is useful

The compiler knows every possible subclass, so `switch` (Java 21) needs no `default`:

```java
sealed interface Shape permits Circle, Square { }
record Circle(double r) implements Shape { }
record Square(double side) implements Shape { }

static double area(Shape s) {
    return switch (s) {
        case Circle c -> Math.PI * c.r() * c.r();
        case Square q -> q.side() * q.side();
    };
}
```

If you add a new shape later, the compiler shows every `switch` that must be updated.

## 89. Records

Many classes only **carry data**: from a database, a file or a web request. For that, you need a lot of code:

```java
class Student {
    private final int id;
    private final String name;

    public Student(int id, String name) {
        this.id = id;
        this.name = name;
    }

    public int getId() { return id; }
    public String getName() { return name; }

    @Override public boolean equals(Object o) { /* compare id and name */ }
    @Override public int hashCode() { /* from id and name */ }
    @Override public String toString() { /* id and name */ }
}
```

A **record** (Java 16) does the same in one line:

```java
record Student(int id, String name) { }
```

```java
Student s1 = new Student(1, "Navin");
Student s2 = new Student(1, "Navin");

System.out.println(s1);             // Student[id=1, name=Navin]
System.out.println(s1.name());      // Navin: name(), not getName()
System.out.println(s1.equals(s2));  // true
System.out.println(s1 == s2);       // false
```

### What Java creates for you

| | |
|---|---|
| Variables | `private final`, one for each item in the brackets |
| Constructor | With all the values |
| Methods to read | `id()` and `name()`, without `get` |
| `equals()`, `hashCode()`, `toString()` | Based on all the values |

There are **no setters**: a record cannot be changed after it is created. Because `equals()` and `hashCode()` are correct, a `HashSet` finds duplicate records.

### Canonical constructor

The **canonical constructor** takes all the values of the record. Java writes it for you, but you can write it yourself to check the values:

```java
// Long form
record Student(int id, String name) {
    public Student(int id, String name) {
        if (id == 0) throw new IllegalArgumentException("id cannot be zero");
        this.id = id;
        this.name = name;
    }
}

// Compact form: no parameters, no assignments
record Student(int id, String name) {
    public Student {
        if (id == 0) throw new IllegalArgumentException("id cannot be zero");
    }
}
```

In the compact form, Java sets `this.id` and `this.name` at the end.

Any other constructor must call another one with `this(...)`:

```java
record Student(int id, String name) {
    public Student() {
        this(1, "Unknown");
    }
}
```

### What a record can and cannot do

| Can | Cannot |
|---|---|
| Have methods | Extend a class (it already extends `java.lang.Record`) |
| Implement interfaces | Be extended (it is `final`) |
| Have `static` variables | Have extra instance variables |
| Have more constructors | Change its values |

**Easy to get wrong:** the variables are `final`, but an object inside can still change. With `record Team(List<String> names)`, `team.names().add("x")` works if the list can be changed.

In Spring Boot, records are a good choice for **DTOs** (Data Transfer Objects), the data a request or response carries. Do not use them for Hibernate or JPA entities, which need a no-argument constructor and values that can change.

## 90. Reading Java's Own Source and Documentation

In the video, the lecturer opens files such as `Consumer.java`. He did not write them. They are **Java's own source code**, which comes with the JDK. The long comments are the documentation, called **Javadoc**.

### How to open them

| Way | How |
|---|---|
| See a short description | Keep the mouse over the name |
| Open the source | **Ctrl + click** the name, or press **F12** |
| Find a class by name | **Ctrl + T** |
| See all methods in the file | **Ctrl + Shift + O** |
| In the browser | [Java 25 API documentation](https://docs.oracle.com/en/java/javase/25/docs/api/) |
| Only the list of methods | `javap java.util.function.Predicate` in the terminal |

### How to read one

This is the real `Consumer.java` from the JDK, shortened:

```java
/**
 * Represents an operation that accepts a single input argument and returns no
 * result.                                              ← what it is for
 *
 * @param <T> the type of the input to the operation    ← what T means
 *
 * @since 1.8                                           ← added in Java 8
 */
@FunctionalInterface                                    // can be a lambda
public interface Consumer<T> {

    /**
     * Performs this operation on the given argument.
     *
     * @param t the input argument
     */
    void accept(T t);                                   // the abstract method

    default Consumer<T> andThen(Consumer<? super T> after) { ... }
}
```

Read in this order:

1. The **first sentence**: what is it for?
2. `interface`, `class`, `final`, `extends`, `implements`: what kind of thing is it?
3. `@FunctionalInterface`: can you use a lambda?
4. The methods **without a body**: what must you write?
5. The `default` methods: what do you get for free?

| Tag | Tells |
|---|---|
| `@since` | Version in which it was added; `1.8` means Java 8 |
| `@param` | What a parameter means |
| `@return` | What is returned |
| `@throws` | Which exceptions can happen, and when |
| `@see` | Related classes or methods |
| `@deprecated` | Do not use any more, and what to use instead |

`T` is a placeholder for a type. `T`, `E` (element), `K` (key), `V` (value) and `R` (result) are common names. `? super T` means "T or one of its parents"; you can ignore it for now.

You can write Javadoc for your own code too. Type `/**` above a method and press Enter in VS Code.

### Interfaces from this course

| Interface | Since | Abstract method | Also has |
|---|---|---|---|
| `Runnable` | 1.0 | `void run()` | |
| `Cloneable` | 1.0 | None (marker) | |
| `Comparable<T>` | 1.2 | `int compareTo(T o)` | |
| `Comparator<T>` | 1.2 | `int compare(T a, T b)` | `reversed()`, `comparing()` |
| `AutoCloseable` | 7 | `void close()` | |
| `Consumer<T>` | 8 | `void accept(T t)` | `andThen()` |
| `Predicate<T>` | 8 | `boolean test(T t)` | `and()`, `or()`, `negate()` |
| `Function<T, R>` | 8 | `R apply(T t)` | `andThen()`, `compose()` |
| `BinaryOperator<T>` | 8 | `T apply(T a, T b)` | `minBy()`, `maxBy()` |

### When features were added

| Version | Features in these notes |
|---|---|
| 1.2 | Collections: `List`, `Set`, `Map` |
| 5 | Generics, enums, annotations, autoboxing, enhanced `for`, `Scanner` |
| 7 | try-with-resources, `switch` with `String`, `0b101`, `1_000` |
| **8 (LTS)** | Lambdas, streams, `Optional`, method references, `default` methods |
| 9 | JShell, `List.of()` |
| 10 | `var` |
| **11 (LTS)** | Run a file directly: `java Hello.java` |
| 14 | `switch` with `->` |
| 15 | Text blocks `"""` |
| 16 | Records, `instanceof` with a variable, `stream.toList()` |
| **17 (LTS)** | Sealed classes; the minimum for Spring Boot 3 and 4 |
| **21 (LTS)** | `switch` with types, virtual threads |
| **25 (LTS)** | Short `void main()`, code before `super()` |

**LTS** (Long-Term Support) versions get updates for years, so companies mostly use these. You have Java 25.

## Quick Revision

| Term | One line |
|---|---|
| JDK | Tools to develop and run Java |
| JShell | Try Java line by line |
| `javac` | Converts `.java` to `.class` |
| Bytecode | Instructions the JVM understands |
| JVM | Runs bytecode; starts from `main` |
| JIT | Converts frequently used bytecode to machine code while running |
| Platform independent | Same bytecode runs on any OS with a compatible JVM |
| Runtime | When the JVM is running the program |
| Variable | Named box that holds data in memory |
| Strongly typed | A variable only accepts compatible values |
| Primitive | 8 basic types that hold the value itself |
| Non-primitive | Holds a reference to an object |
| Unicode | Gives every character a number |
| Literal | Fixed value written directly in the code |
| Conversion | Automatic change from a smaller range to a larger one |
| Casting | Manual change using `(type)`; may lose data |
| Type promotion | `byte`, `short` and `char` become `int` in arithmetic |
| `++num` / `num++` | Add first, then use / use first, then add |
| Relational operators | Compare two values and give a `boolean` |
| Short-circuit | `&&` and `\|\|` skip the right side when the left decides the answer |
| Bitwise operators | Work on individual bits |
| Ternary | `condition ? a : b` |
| `switch` | Compares one value with fixed options; remember `break` |
| `for` / `while` / `do while` | Known count / unknown count / at least once |
| Class / object | Blueprint / real instance created with `new` |
| Overloading | Same name, different parameters |
| Overriding | Child class replaces the parent's method |
| Stack | Method calls and local variables |
| Heap | Objects and their instance variables |
| Array | Fixed number of values of the same type; index starts at 0 |
| Jagged array | 2D array whose rows have different lengths |
| `ArrayList` | Can grow and shrink, like a C++ `vector` |
| String pool | Area in the heap where string literals are shared |
| Immutable | Cannot change after it is created, such as `String` |
| `StringBuilder` / `StringBuffer` | Mutable; not thread-safe / thread-safe |
| `static` | Belongs to the class; shared by all objects |
| Static method | No object needed; cannot directly use instance variables |
| Static block | Runs once, when the class is initialized |
| Class loader | Loads `.class` files into the JVM |
| `Class.forName()` | Loads and initializes a class without creating an object |
| Encapsulation | Private data, accessed through methods |
| `this` | The current object |
| Constructor | Sets up an object; class name and no return type |
| Anonymous object | Object without a reference variable; used once |
| Inheritance | `class Child extends Parent`; an "is a" relationship |
| Composition | An object as an instance variable; a "has a" relationship |
| Multiple inheritance | Not allowed with classes, because of ambiguity |
| `super` | The parent part of the object; `super()` calls the parent's constructor |
| `Object` | Parent of every class |
| Package | Folder of related classes; `import` lets you use the short name |
| `java.lang` | Imported automatically: `String`, `System`, `Object` |
| Default access | No keyword; visible only in the same package |
| Polymorphism | Overloading (compile time) and overriding (runtime) |
| Dynamic method dispatch | The actual object decides which overridden method runs |
| Upcasting / downcasting | Child to parent (automatic) / parent to child (cast needed) |
| `final` | Variable: no reassigning; method: no overriding; class: no inheritance |
| `==` / `.equals()` | Same object / same content, if the class overrides it |
| Wrapper class | Object version of a primitive: `int` → `Integer` |
| Autoboxing / auto-unboxing | Automatic `int` → `Integer` / `Integer` → `int` |
| `Integer.parseInt()` | Converts text to an `int` |
| Abstract method | No body; a child must implement it |
| Abstract class | Cannot create objects of it; may have normal methods too |
| Concrete class | A class that is not abstract |
| Inner class | Class inside a class; create with `obj.new B()` |
| Anonymous inner class | Class without a name, written and created at once |
| Interface | A design; methods are `public abstract`, variables are `public static final` |
| `implements` | Class → interface; several are allowed |
| Functional interface | Exactly one abstract method |
| Lambda | Short way to implement a functional interface: `(i, j) -> i + j` |
| Marker interface | No methods; only labels a class |
| Enum | Type with a fixed list of named constants |
| `values()` / `ordinal()` | Array of all constants / position from 0 |
| Annotation | Metadata about code, such as `@Override` |
| Serialization / deserialization | Object → bytes / bytes → object |
| `transient` | This variable is not serialized |
| Exception | Problem at runtime that interrupts the normal flow |
| `try` / `catch` / `finally` | May fail / handles the failure / runs either way |
| `Throwable` | Parent of `Error` and `Exception` |
| Checked / unchecked | Compiler forces you to handle it / does not (`RuntimeException`) |
| `throw` / `throws` | Throws an exception object / declares that a method may throw |
| Custom exception | Your class that extends `Exception` or `RuntimeException` |
| `BufferedReader` / `Scanner` | Fast, reads lines as text / easy, reads each type |
| try-with-resources | `try (resource) { }` closes the resource automatically |
| Thread | Smallest unit of work; threads share the heap |
| Scheduler | Part of the OS that decides which thread runs |
| `start()` / `run()` | Starts a new thread / the work it does |
| `sleep()` / `join()` | Pause this thread / wait for another thread to finish |
| `Runnable` | Interface with only `run()`; give it to a `Thread` |
| Race condition | Result depends on the timing of threads |
| `synchronized` | One thread at a time per object |
| `wait()` / `notify()` | Give up the lock and wait / wake up a waiting thread |
| `Collection` / `Collections` | Interface / class with helper methods |
| Generics | `List<Integer>`: the type is checked at compile time |
| `List` / `Set` / `Queue` / `Map` | Index / unique / in turn / key and value |
| `HashSet` / `LinkedHashSet` / `TreeSet` | No order / order of adding / sorted |
| `HashMap` / `TreeMap` | No order / sorted by key |
| Iterator | Goes through a collection one value at a time |
| `Comparable` / `Comparator` | Order inside the class / order outside the class |
| `Consumer` / `Predicate` / `Function` | Takes a value / returns true or false / returns a new value |
| Stream | Flow of values; used once; does not change the list |
| `filter` / `map` / `reduce` | Keep some / change each / combine into one |
| Intermediate / terminal | Returns a stream, lazy / gives the result and starts the work |
| `parallelStream()` | Uses several threads; good only for heavy work |
| Unix epoch | 1 January 1970, 00:00 UTC; computers count time from here |
| `Optional` | Box with a value or empty; helps avoid `null` |
| Method reference | `String::toUpperCase`, instead of a lambda that only calls one method |
| Constructor reference | `Student::new` |
| `var` | Compiler finds the type of a local variable; the type stays fixed |
| Sealed class | Only the classes in `permits` can extend it |
| `non-sealed` | Opens a permitted subclass to everyone again |
| Record | Short class that carries data and cannot be changed |
| Canonical constructor | Takes all the values of a record |
| Javadoc / `@since` | Documentation in the source / version in which it was added |

## Check Yourself

1. Why is Java platform independent when the JVM is not?
2. What is the difference between `javac Hello.java` and `java Hello`?
3. Why is `main` declared `static`?
4. What is the difference between `javac` and the JIT compiler?
5. Can you run a `.class` file with only a JRE? Can you compile a `.java` file with it?
6. What is the difference between a variable and a database?
7. Why does `float f = 6.5;` give an error?
8. Is `String` a primitive type?
9. Why is `char` 2 bytes in Java?
10. One `.java` file has three classes. How many `.class` files are created?
11. In `int age = 20;`, which part is the variable and which is the literal?
12. What does `System.out.println(012);` print, and why?
13. What is the difference between conversion and casting?
14. What is the value of `(byte) 257`, and why?
15. Why does `byte r = a * b;` fail when `a` and `b` are both `byte`?
16. If `num` is 7, what are `result` and `num` after `int result = num++;`?
17. What is the difference between `=` and `==`?
18. What is the value of `n` after `int n = 5; boolean r = n > 10 && ++n > 0;`?
19. What is the difference between `&&` and `&` on `boolean` values?
20. What happens if you forget `break` in a `switch`?
21. Which loop would you use to read database rows, and why?
22. What is the difference between a class and an object?
23. What is the difference between overloading and overriding?
24. An `int` instance variable: is it stored in the stack or the heap?
25. After `Calculator b = a;`, how many objects are there?
26. Can the size of an array change after it is created? What would you use instead?
27. Why is `(int) Math.random() * 100` always 0?
28. What does `new Student[3]` create?
29. What is the difference between `==` and `.equals()` for strings?
30. After `String s = "Navin"; s.concat(" Reddy");`, what is `s`?
31. When would you use `StringBuilder` instead of `String`?
32. Why do we make variables `private` and write getters and setters?
33. Why does `age = age;` in a setter not work?
34. When does Java add a default constructor?
35. Why can a static method not use an instance variable directly? How do you solve it?
36. You create 3 `Mobile` objects. How many times do the static block and the constructor run?
37. What does `Class.forName("Mobile")` do, and does the constructor run?
38. In `class Dog extends Animal`, which is the parent?
39. Is "Car and Engine" an "is a" or a "has a" relationship?
40. Why does Java not allow `class C extends A, B`?
41. What is the difference between `this()` and `super()`?
42. `B extends A`. Which constructor's message prints first for `new B()`?
43. Your class has no `extends`. Why does it still have `toString()`?
44. By its name, what is `Human()`, and what is `DATA`?
45. Why do you import `ArrayList` but not `String`?
46. Does `import java.util.*;` also import packages inside `java.util`?
47. `B extends A`. Which line is an error: `A x = new B();` or `B y = new A();`?
48. After `A obj = new B();`, what decides which `show()` runs, and what decides which methods you can call?
49. Why does Java not have a `virtual` keyword?
50. What does `final` do on a variable, a method and a class?
51. Why should `equals()` take an `Object` and not a `Laptop`?
52. Does downcasting an object lose data, as `(int) 4.5` does?
53. What is the difference between boxing and autoboxing?
54. Why can you not write `ArrayList<int>`?
55. `Integer c = 128, d = 128;`. Why is `c == d` false?
56. Can an abstract class have no abstract methods? Can it have a constructor?
57. What happens if a child does not implement all the abstract methods?
58. How do you create an object of an inner class, and of a static nested class?
59. What is the difference between an anonymous object and an anonymous class?
60. Why must a method that implements an interface be `public`?
61. Why are interface variables `static` and `final`?
62. Why can a class implement many interfaces but extend only one class?
63. Why does a lambda work only with a functional interface?
64. Why is an enum constructor private?
65. Can you compare enums with `==`? Why?
66. What happens without `@Override` if you misspell the method name?
67. Why does `Serializable` have no methods?
68. If the second of three lines in `try` fails, does the third one run?
69. Why must `catch (Exception e)` come last?
70. Do checked exceptions happen at compile time?
71. What is the difference between `throw` and `throws`?
72. What is the difference between an `Error` and an `Exception`?
73. How do you create a custom unchecked exception?
74. You type `5`. Why does `System.in.read()` give 53?
75. Why can `nextLine()` after `nextInt()` return an empty string?
76. Why is try-with-resources better than closing in `finally`?
77. What happens if you call `run()` instead of `start()`?
78. Does a thread with priority 10 always finish first?
79. Why would you use `Runnable` instead of extending `Thread`?
80. Two threads call `count++` on the same object. Why can the result be too low?
81. What does `synchronized` do?
82. What is the difference between `sleep()` and `wait()`?
83. What is the difference between `Collection` and `Collections`?
84. Why is `a.get(0)` an error in `Collection<Integer> a = new ArrayList<>();`?
85. Why should you write `List<Integer>` and not just `List`?
86. Which set keeps values sorted, and which keeps the order of adding?
87. What happens if you `put()` a key that already exists?
88. Does `Map` extend `Collection`?
89. When would you use `Comparator` instead of `Comparable`?
90. Why can you pass a lambda to `forEach()`?
91. What happens if you use the same stream twice?
92. Which interfaces do `filter` and `map` need, and what do their methods return?
93. In `reduce(0, (c, e) -> c + e)`, what are `0`, `c` and `e`?
94. Why does a stream with only `filter()` do nothing?
95. Is `parallelStream()` always faster?
96. What is the difference between `get()` and `orElse()` on an empty `Optional`?
97. Write `names.forEach(n -> System.out.println(n));` as a method reference.
98. Does `var` make Java dynamically typed?
99. Why is `var x;` an error?
100. Which three modifiers can a permitted subclass have?
101. Why can a sealed interface's child interface not be `final`?
102. How do you read the `name` of a record, and how do you change it?
103. What is a canonical constructor?
104. You open `Predicate.java` and see `@since 1.8`. What does it mean?

<details>
<summary>Answers</summary>

1. The same bytecode runs everywhere, but each OS needs its own JVM to run it.
2. The first compiles source code to bytecode. The second starts the JVM and runs that bytecode.
3. So the JVM can call it without creating an object first.
4. `javac` converts source to bytecode before running. JIT converts bytecode to machine code while running.
5. Yes, you can run it. No, you cannot compile, because `javac` comes with the JDK.
6. A variable holds data temporarily while the program runs. A database stores it permanently.
7. `6.5` is a `double`, which does not fit safely in a `float`. Write `6.5f`.
8. No, it is a class.
9. Java uses Unicode, which has far more characters than 1 byte can represent.
10. Three, one for each class.
11. `age` is the variable and `20` is the literal.
12. `10`. The leading zero makes it octal: 1 × 8 + 2 = 10.
13. Conversion is automatic and goes to a larger range. Casting is written by you and can lose data.
14. `1`. A `byte` has 256 values, so it wraps around: 257 - 256 = 1.
15. Java promotes both to `int`, so the result is an `int`. Use `int r` or cast with `(byte) (a * b)`.
16. `result` is 7 and `num` is 8.
17. `=` stores a value. `==` compares two values and gives `true` or `false`.
18. `5`. The left side is `false`, so `++n` is skipped.
19. `&&` skips the right side when the left is `false`. `&` always evaluates both sides.
20. Java continues into the next cases until it finds a `break` or the `switch` ends.
21. `while`, because you do not know how many rows there are.
22. A class is the blueprint. An object is created from it in memory with `new`.
23. Overloading uses the same name with different parameters. Overriding redefines a parent's method in a child class with the same parameters.
24. The heap, because it is part of the object.
25. One. `a` and `b` hold the address of the same object.
26. No. Use an `ArrayList`.
27. The cast applies to `Math.random()` first and gives 0. Write `(int) (Math.random() * 100)`.
28. An array with 3 places, all `null`. It does not create any `Student` objects.
29. `==` checks whether both are the same object. `.equals()` compares the text.
30. Still `"Navin"`. Strings are immutable, and the new string was not stored.
31. When the text changes many times, such as in a loop.
32. To control how the data is read and changed, such as rejecting a negative age.
33. Both names refer to the parameter. Use `this.age = age;`.
34. Only when the class has no constructor at all.
35. It is called without an object, so Java does not know whose variable to use. Pass an object to the method.
36. The static block runs once and the constructor runs 3 times.
37. It loads and initializes the class, so the static block runs if it has not run already. The constructor does not run.
38. `Animal`, the class after `extends`.
39. "Has a": a car has an engine. Use an instance variable, not `extends`.
40. If both parents had the same method, Java could not know which one to use.
41. `this()` calls another constructor of the same class. `super()` calls a constructor of the parent.
42. `A`'s, because the parent's constructor runs first.
43. Java makes it extend `Object`, which has `toString()`.
44. `Human()` is a constructor and `DATA` is a constant.
45. `String` is in `java.lang`, which is imported automatically. `ArrayList` is in `java.util`.
46. No, only the classes directly in `java.util`.
47. `B y = new A();`, because not every `A` is a `B`.
48. The actual object (`B`) decides which `show()` runs. The reference type (`A`) decides what you can call.
49. Normal instance methods can already be overridden. Use `final` to prevent it.
50. The variable cannot be reassigned, the method cannot be overridden and the class cannot be inherited.
51. With `Laptop` it is overloading, so the inherited `equals(Object)` is still there and collections use that one.
52. No. Only the reference type changes, and the object stays the same. A wrong downcast throws `ClassCastException`.
53. Both turn a primitive into an object. In boxing you call `Integer.valueOf(7)`. In autoboxing the compiler does it for you.
54. Collections hold only objects, and `int` is a primitive. Use `ArrayList<Integer>`.
55. `==` compares objects, and only -128 to 127 are sure to be reused. Use `.equals()`.
56. Yes to both. The constructor runs when a child object is created.
57. It is a compile error, unless the child is also `abstract`.
58. `obj.new B()` for an inner class, using an outer object. `new A.C()` for a static one.
59. `new A();` is an object with no variable name. `new A() { ... };` creates a child class with no name, and an object of it.
60. Interface methods are public automatically, and an override cannot have stricter access.
61. An interface has no objects to hold instance variables, so there is one shared copy, and nobody should change it.
62. Abstract methods have no body, so there is nothing to choose between. Two parent classes could have different bodies for the same method.
63. With only one abstract method, Java knows which one the lambda implements.
64. The constants are fixed, so no one outside may create more.
65. Yes, because there is only one object for each constant.
66. It compiles as a new method, and the parent's version runs instead.
67. It is a marker interface. It only tells Java that objects of the class may be serialized.
68. No. Java goes straight to the matching `catch` and does not return to `try`.
69. It matches every exception, so the blocks after it could never run. The compiler reports an error.
70. No. They happen at runtime. The compiler only checks that you handled or declared them.
71. `throw` throws an exception object inside a method. `throws` declares that a method may throw one, so the caller must deal with it.
72. An `Error` is a serious JVM or system problem that you normally do not handle. An `Exception` is a problem your program can handle.
73. Extend `RuntimeException` and pass the message with `super(message)`.
74. It returns the code of the character, and the code of `'5'` is 53.
75. `nextInt()` leaves the Enter in the input, and `nextLine()` reads it. Add an extra `sc.nextLine();`.
76. It is shorter, and Java always closes the resource, so you cannot forget.
77. It is a normal method call. No new thread starts, so nothing runs in parallel.
78. No. Priority is only a suggestion to the scheduler.
79. The class can still extend another class, and `Runnable` works with lambdas.
80. `count++` is read, add and write. Both threads can read the same value, so one increase is lost.
81. It lets only one thread at a time run that method on the same object.
82. `sleep()` wakes up after a time and keeps the lock. `wait()` gives up the lock and wakes up on `notify()`.
83. `Collection` is an interface, the parent of `List`, `Set` and `Queue`. `Collections` is a class with helper methods such as `sort()`.
84. The reference type is `Collection`, which has no `get()`. Use `List`.
85. The compiler then rejects wrong types, and you do not need casts.
86. `TreeSet` is sorted. `LinkedHashSet` keeps the order of adding.
87. The old value is replaced, and `put()` returns the old value.
88. No. It stores pairs, so it is a separate interface.
89. When you need several orders, or cannot change the class.
90. It needs a `Consumer`, which is a functional interface with one abstract method, `accept()`.
91. You get an `IllegalStateException`. Call `stream()` again for a new one.
92. `filter` needs a `Predicate`, and `test()` returns a `boolean`. `map` needs a `Function`, and `apply()` returns the new value.
93. `0` is the starting value, `c` is the result so far and `e` is the next element.
94. `filter()` is an intermediate operation. Streams are lazy and wait for a terminal operation.
95. No. Splitting the work costs time, so small tasks gain nothing.
96. `get()` throws `NoSuchElementException`. `orElse()` returns the value you give it.
97. `names.forEach(System.out::println);`
98. No. The compiler fixes the type once, at compile time, and it cannot change.
99. There is no value from which the compiler can find the type.
100. `final`, `sealed` or `non-sealed`.
101. An interface exists to be implemented or extended, so `final` would make it useless. Use `sealed` or `non-sealed`.
102. Read it with `s.name()`. You cannot change it; create a new record instead.
103. The constructor with all the values of the record. Java writes it unless you do.
104. It was added in Java 8, so older versions do not have it.

</details>
