# JDBC

- **Video:** [starts at 26:12:28](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=94348s)
- **Source code:** [navinreddy20/Javacode](https://github.com/navinreddy20/Javacode), the six folders that start with `Lecture-`
- **Tested with:** JDK 25, PostgreSQL 18.4 and the PostgreSQL driver 42.7.15. Outputs and error messages below are real. Wrong passwords, MySQL and the IDE steps were not tested here.

## 1. Data, Files and Databases

**Data** becomes **information** when it is stored and organised so that it is useful. A Java program can keep it in two places:

```text
                Java
               /    \
            Files    Database
       (java.io.*)     (JDBC)
```

| | Files (`java.io`) | Database |
|---|---|---|
| Finding one record | Read the file until you find it | `where sid = 1`, fast with an index |
| Many users at the same time | Data can get mixed up | Handled safely |
| Rules for data | You check them yourself | Types, `primary key`, `check` |
| Relations | You build them | Tables with keys |
| Crash during a change | File can be half written | Transactions undo it |

Use files for configuration and logs. Use a database for application data.

The database can be **local** (your computer), on a **server** in the company, or in the **cloud** (for example AWS RDS). For JDBC only the address changes.

### SQL, very short

| Group | Commands |
|---|---|
| DDL: define tables | `create table`, `alter table`, `drop table` |
| DML: change data | `insert`, `update`, `delete` |
| DQL: read data | `select` |
| TCL: transactions | `commit`, `rollback` |

## 2. What JDBC Is

**JDBC** means **Java Database Connectivity**. It is the standard Java API for talking to relational databases. It is in the packages `java.sql` and `javax.sql`, and has been part of Java since **JDK 1.1**.

```text
 Java App  -->  JDBC API     -->  DriverManager  -->  JDBC Driver  -->  Database
               (java.sql)                            (a JAR from the
               interfaces                             database vendor)
```

One API works with many databases:

```text
              --- MySQL driver ------>  MySQL
 Java App  --+--- Oracle driver ----->  Oracle
              --- PostgreSQL driver -->  PostgreSQL
```

**C++ comparison:** C++ has no standard database API. Each database has its own library. JDBC gives Java one API for all of them.

Spring JDBC, Hibernate and Spring Data JPA, which come later in this course, all use JDBC underneath.

## 3. Interfaces, Abstract Methods and Polymorphism

The JDBC types you use are mostly **interfaces**:

| Type | Kind | Since |
|---|---|---|
| `Connection` | interface | 1.1 |
| `Statement` | interface | 1.1 |
| `PreparedStatement` | interface, extends `Statement` | 1.1 |
| `CallableStatement` | interface, extends `PreparedStatement` | 1.1 |
| `ResultSet` | interface | 1.1 |
| `Driver` | interface | 1.1 |
| `Savepoint` | interface | 1.4 |
| `DriverManager` | **class** | 1.1 |
| `SQLException` | **class**, a checked exception | 1.1 |

Interface methods are **`public abstract`** without you writing it, as you learned in Core Java. So `java.sql` only says **what** a connection can do. **How** it is done is written by each database company in its driver.

Print the real class behind the interface:

```java
Connection con = DriverManager.getConnection(url, user, pass);
System.out.println(con.getClass().getName());
```

```text
org.postgresql.jdbc.PgConnection
```

`PgConnection implements Connection`. Your variable has the interface type, but the object is PostgreSQL's class. When you call `con.createStatement()`, PostgreSQL's code runs. This is **runtime polymorphism**.

So you can change the database by changing the driver JAR and the URL. Your code, written against the interfaces, stays the same, as long as the SQL itself works on both databases.

Open `Connection.java` with Ctrl + click: you will see only method declarations with Javadoc, no code. `Connection` and `Statement` extend `AutoCloseable`, which is why they work in try-with-resources.

## 4. Driver Types

| Type | Name | How it works | Today |
|---|---|---|---|
| 1 | JDBC-ODBC bridge | Through Windows ODBC | Removed in Java 8 |
| 2 | Native API | Java + the database's C library | Rare |
| 3 | Network protocol | Through a middle server | Rare |
| 4 | **Thin, pure Java** | Talks the database's own network protocol | **Normal** |

The PostgreSQL and MySQL drivers are type 4: one JAR, nothing else to install.

## 5. Setting Up PostgreSQL

The lecturer uses PostgreSQL. Download it from <https://www.postgresql.org/download/>. The installer asks for a **password for the user `postgres`**. Remember it. The default port is **5432**.

Create the database and table with **pgAdmin** (installed with it) or the terminal:

```bash
psql -U postgres
```

```sql
create database demo;
\c demo
create table student (
    sid   int primary key,
    sname varchar(50),
    marks int
);
insert into student values (1, 'Navin', 78), (2, 'Kiran', 65), (3, 'Harsh', 90);
select * from student;
```

`\c demo` connects to the new database, and `\q` quits. If `psql` is not found on Windows, add `C:\Program Files\PostgreSQL\18\bin` to `Path`.

## 6. Adding the Driver JAR

Java has the interfaces. The **driver JAR** has the classes. Without it you get:

```text
java.sql.SQLException: No suitable driver found for jdbc:postgresql://localhost:5432/demo
```

The lecturer downloads it from <https://mvnrepository.com>: search **postgresql**, open `org.postgresql » postgresql`, choose a version, and click the **jar** link next to "Files". The repo uses 42.7.3. The newest is 42.7.15.

### With Maven (best)

You learned this already. Maven downloads the JAR for you:

```xml
<dependency>
    <groupId>org.postgresql</groupId>
    <artifactId>postgresql</artifactId>
    <version>42.7.15</version>
</dependency>
```

Gradle: `implementation 'org.postgresql:postgresql:42.7.15'`

### Without Maven

| Tool | Steps |
|---|---|
| **VS Code** (plain Java project) | In the Explorer, open **Java Projects** → **Referenced Libraries** → **+**, choose the JAR. It is saved in `.vscode/settings.json` |
| **IntelliJ** (the lecturer's) | File → Project Structure → Libraries → **+** → Java → choose the JAR |
| **Eclipse** | Right-click project → Build Path → Configure Build Path → Libraries → Add External JARs |

From the terminal, put the JAR on the **classpath** with `-cp`:

| Linux, Mac | Windows (cmd and PowerShell) |
|---|---|
| `java -cp "postgresql-42.7.15.jar:." DemoJdbc.java` | `java -cp "postgresql-42.7.15.jar;." DemoJdbc.java` |

The separator is `:` on Linux and `;` on Windows. `.` is the current folder. Since Java 11, `java DemoJdbc.java` compiles and runs one file in one step.

The lecturer's `.idea` folder shows the JAR was in `Downloads/postgresql-42.7.3.jar`. If that file moves, the project breaks. This is one reason to use Maven.

## 7. The Seven Steps

The lecturer's list, also written as a comment in every repo file:

| Step | Code |
|---|---|
| 1. Import the package (and add the driver JAR) | `import java.sql.*;` |
| 2. Load and register the driver | `Class.forName("org.postgresql.Driver");` (optional today) |
| 3. Establish the connection | `Connection con = DriverManager.getConnection(url, user, pass);` |
| 4. Create the statement | `Statement st = con.createStatement();` |
| 5. Execute the query | `ResultSet rs = st.executeQuery(sql);` |
| 6. Process the result | `while (rs.next()) { ... }` |
| 7. Close | `con.close();` |

### First program (lecture)

```java
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.Statement;

public class DemoJdbc {
    public static void main(String[] args) throws Exception {
        String url = "jdbc:postgresql://localhost:5432/demo";
        String uname = "postgres";
        String pass = "your password";
        String sql = "select sname from student where sid=1";

        Connection con = DriverManager.getConnection(url, uname, pass);
        System.out.println("Connection established");

        Statement st = con.createStatement();
        ResultSet rs = st.executeQuery(sql);
        rs.next();
        String name = rs.getString("sname");
        System.out.println("Name of a student is " + name);

        con.close();
        System.out.println("Connection closed");
    }
}
```

```text
Connection established
Name of a student is Navin
Connection closed
```

`throws Exception` keeps the example short. Most JDBC methods throw the checked exception `SQLException`. Section 19 shows proper handling.

**Do not write your real password in code that goes to GitHub.** The repo shows the lecturer's local password. Section 21 shows a safer way.

## 8. Loading and Registering the Driver

### The old way: Class.forName()

```java
Class.forName("org.postgresql.Driver");
```

You know `Class.forName` from Core Java: it **loads a class** by its name, and loading runs the class's **`static` block**. The driver's static block registers it:

```java
public class Driver implements java.sql.Driver {
    static {
        DriverManager.registerDriver(new Driver());    // simplified idea
    }
}
```

So `Class.forName` was used only for this side effect. Its result is ignored.

If the JAR is missing, `forName` fails at once with `ClassNotFoundException: org.postgresql.Driver`.

### Today: automatic

Since **JDBC 4.0** (Java 6), drivers register themselves. Each driver JAR contains the file `META-INF/services/java.sql.Driver` with one line:

```text
org.postgresql.Driver
```

`DriverManager` reads these files with the service loader when it is first used. That is why the line is a comment in the lecturer's code and it still works. You see `Class.forName` in old code, and sometimes in special setups such as some web servers.

### DriverManager

`DriverManager` is a **class** with static methods. It keeps a list of registered drivers. For `getConnection(url, ...)` it asks each driver whether it accepts the URL, and uses the first that does.

| Method | Use |
|---|---|
| `getConnection(url, user, password)` | Usual way |
| `getConnection(url, properties)` | User, password and other settings in a `Properties` object |
| `getConnection(url)` | Everything in the URL: `...demo?user=postgres&password=...` |
| `getDrivers()` | All registered drivers |
| `registerDriver(driver)` | Register by hand. Drivers do this themselves |

## 9. Connection URL

```text
jdbc:postgresql://localhost:5432/demo
 |       |           |       |    |
 |    subprotocol   host    port  database
 protocol (always jdbc)
```

| Database | URL | Default port |
|---|---|---|
| PostgreSQL | `jdbc:postgresql://localhost:5432/demo` | 5432 |
| MySQL | `jdbc:mysql://localhost:3306/demo` | 3306 |
| Oracle | `jdbc:oracle:thin:@localhost:1521/XEPDB1` | 1521 |
| SQL Server | `jdbc:sqlserver://localhost:1433;databaseName=demo` | 1433 |
| H2 (in memory) | `jdbc:h2:mem:demo` | none |
| SQLite (a file) | `jdbc:sqlite:demo.db` | none |

| Driver class for `Class.forName` | |
|---|---|
| PostgreSQL | `org.postgresql.Driver` |
| MySQL | `com.mysql.cj.jdbc.Driver` |
| Oracle | `oracle.jdbc.OracleDriver` |

For a cloud database, only `localhost` changes, for example to an AWS RDS address.

## 10. Statement and the Execute Methods

```java
Statement st = con.createStatement();
```

A `Statement` sends SQL text to the database.

| Method | Use for | Returns |
|---|---|---|
| `executeQuery(sql)` | `select` | `ResultSet` with the rows |
| `executeUpdate(sql)` | `insert`, `update`, `delete`, also `create table` | `int`: number of rows changed (0 for DDL) |
| `execute(sql)` | Anything | `boolean`: **`true` if the result is a `ResultSet`** |

The tested results:

```text
execute select         -> true
execute insert         -> false      getUpdateCount() = 1
executeUpdate update   -> 1
executeUpdate (no row) -> 0
executeUpdate delete   -> 1
executeUpdate create   -> 0
```

**`execute()` returning `false` does not mean it failed.** It means "no rows came back". A failure is always an `SQLException`.

After `execute`, get the result with `getResultSet()` if it was `true`, or `getUpdateCount()` if it was `false`.

Using the wrong method fails:

| Mistake | Message |
|---|---|
| `executeQuery("insert ...")` | `No results were returned by the query.` (but the row may still be inserted) |
| `executeUpdate("select ...")` | `A result was returned when none was expected.` |

**Use `executeUpdate` for changes.** The number tells you whether it really worked: an `update` that returns `0` found no row.

## 11. ResultSet

A `ResultSet` is the table of rows that a `select` returns. It has a **cursor** that starts **before the first row**:

```text
          cursor
            |
            v      (before first)
   row 1:  1 | Navin | 78
   row 2:  2 | Kiran | 65
   row 3:  3 | Harsh | 90
                   (after last)
```

`rs.next()` moves the cursor one row down and returns `true` if there is a row, `false` at the end.

If you read before calling `next()`:

```text
ResultSet not positioned properly, perhaps you need to call next.
```

### Fetching all records (lecture)

```java
ResultSet rs = st.executeQuery("select * from student");
while (rs.next()) {
    System.out.print(rs.getInt(1) + " - ");
    System.out.print(rs.getString(2) + " - ");
    System.out.println(rs.getInt(3));
}
```

```text
1 - Navin - 78
2 - Kiran - 65
3 - Harsh - 90
```

For one row, use `if (rs.next())`, not just `rs.next()`. The lecturer's single-row example breaks if the student does not exist.

### Reading columns

| By index | By name |
|---|---|
| `rs.getInt(1)` | `rs.getInt("sid")` |

- **Column numbers start at 1**, not 0. `getString(0)` gives `The column index is out of range: 0`.
- By name is easier to read and does not break when the column order changes.
- With `select *`, the order is the order of the table. Naming the columns in the `select` is safer.

| SQL type | Java method | Java type |
|---|---|---|
| `int`, `integer` | `getInt` | `int` |
| `bigint` | `getLong` | `long` |
| `varchar`, `text` | `getString` | `String` |
| `numeric`, `decimal` | `getBigDecimal` | `BigDecimal` (use it for money, never `double`) |
| `double precision` | `getDouble` | `double` |
| `boolean` | `getBoolean` | `boolean` |
| `date` | `getObject(i, LocalDate.class)` | `LocalDate` |
| `timestamp` | `getObject(i, LocalDateTime.class)` | `LocalDateTime` |
| Any | `getObject` | `Object` |

### NULL values

A primitive cannot be `null`. For a SQL `NULL`, `getInt` returns **`0`**:

```text
getInt -> 0    wasNull() -> true    getObject -> null
```

So `0` could be a real 0 or a missing value. Check `rs.wasNull()` right after reading, or use `rs.getObject(1, Integer.class)`.

## 12. CRUD Operations (lecture)

**CRUD** = Create, Read, Update, Delete:

| CRUD | SQL | Method |
|---|---|---|
| Create | `insert` | `executeUpdate` |
| Read | `select` | `executeQuery` |
| Update | `update` | `executeUpdate` |
| Delete | `delete` | `executeUpdate` |

```java
st.executeUpdate("insert into student values (5, 'John', 48)");
st.executeUpdate("update student set sname = 'Max' where sid = 5");
st.executeUpdate("delete from student where sid = 5");
```

The repo uses `st.execute(sql)` for these. It works, but ignores whether a row was changed.

**Forgetting `where`** in `update` or `delete` changes **every row**. Write the `where` first.

## 13. Problems with Statement (lecture)

Values usually come from the user. With `Statement` you have to build the SQL text yourself:

```java
int sid = 101;
String sname = "Max";
int marks = 48;
String sql = "insert into student values (" + sid + ",'" + sname + "'," + marks + ")";
```

This has three problems.

**1. Hard to read and write.** Every quote and comma must be right.

**2. Breaks with special characters.** The name `O'Brien` ends the text early:

```text
Unterminated string literal started at position 38 in SQL insert into student values (7,'O'Brien',50)
```

**3. SQL injection, a serious security hole.** The user types SQL instead of a name:

```java
String name = "x' or '1'='1";
String sql = "select count(*) from student where sname = '" + name + "'";
```

The database receives:

```sql
select count(*) from student where sname = 'x' or '1'='1'
```

`'1'='1'` is always true, so **all 3 students** are returned, although no student is called `x`. In a login form, this kind of input can log in without the right password. Other inputs can delete data.

## 14. PreparedStatement (lecture)

Write `?` where values go, then set them with methods:

```java
String sql = "insert into student values (?, ?, ?)";
PreparedStatement st = con.prepareStatement(sql);
st.setInt(1, sid);
st.setString(2, sname);
st.setInt(3, marks);
st.executeUpdate();
```

- `?` is a **placeholder**. Numbers start at **1**, from left to right.
- The SQL is sent first, the values separately. The database treats a value **only as data**, never as SQL.
- `execute()`, `executeQuery()` and `executeUpdate()` take **no argument** here, because the SQL was given to `prepareStatement`.

The same injection input, tested:

| | Rows found for `x' or '1'='1` |
|---|---|
| `Statement` | **3** (all) |
| `PreparedStatement` | **0** (correct) |

`O'Brien` is also saved correctly, without any extra work.

| | `Statement` | `PreparedStatement` |
|---|---|---|
| Values | Joined into the text | `?` and `setXxx` |
| SQL injection | **Possible** | Prevented |
| Quotes in values | Break the SQL | Handled |
| Same SQL many times | Parsed each time | Can be reused, often faster |
| Use for | Fixed SQL without input, DDL | **Everything with values** |

**Rule: always use `PreparedStatement` when a value comes from outside.**

| Setter | For |
|---|---|
| `setInt`, `setLong`, `setDouble`, `setBoolean` | Numbers, true or false |
| `setString` | Text |
| `setBigDecimal` | Money |
| `setObject(i, LocalDate.now())` | Dates and times |
| `setNull(i, Types.INTEGER)` | SQL `NULL` |
| `clearParameters()` | Remove all values |

Forgetting a value gives `No value specified for parameter 1.` A wrong number gives `The column index is out of range: 4, number of columns: 3.`

`?` works only for **values**. Table or column names cannot be `?`. If they come from the user, check them against a fixed list.

## 15. Closing Resources

A connection holds memory and a network connection on the database server. Databases allow only a limited number of connections. If they are never closed, the application can stop working.

Close in reverse order: `ResultSet`, `Statement`, `Connection`. Closing the connection also closes its statements. But if an exception happens before `con.close()`, the lecturer's code never closes it.

**try-with-resources** (Core Java, section on exceptions) closes everything, even when there is an error:

```java
static void printStudents(String url, String user, String pass) throws SQLException {
    String sql = "select sid, sname, marks from student where marks > ?";
    try (Connection con = DriverManager.getConnection(url, user, pass);
         PreparedStatement st = con.prepareStatement(sql)) {
        st.setInt(1, 60);
        try (ResultSet rs = st.executeQuery()) {
            while (rs.next()) {
                System.out.println(rs.getInt("sid") + " " + rs.getString("sname"));
            }
        }
    }
}
```

This works because `Connection`, `Statement` and `ResultSet` extend `AutoCloseable`.

Using a closed statement gives `This statement has been closed.`

## 16. Batch Processing

Sends many commands in **one trip** to the database. Much faster for many rows:

```java
PreparedStatement ps = con.prepareStatement("insert into student values (?, ?, ?)");
for (int i = 10; i < 13; i++) {
    ps.setInt(1, i);
    ps.setString(2, "S" + i);
    ps.setInt(3, 40 + i);
    ps.addBatch();                  // collect
}
int[] counts = ps.executeBatch();   // send all
```

```text
[1, 1, 1]
```

The array has the number of changed rows for each command. A `Statement` can also collect different SQL texts with `addBatch(sql)`.

## 17. Transactions

A **transaction** is a group of changes that happen **all or not at all**. The example: moving money is two updates. If only the first works, money disappears.

| Property (ACID) | Meaning |
|---|---|
| **Atomicity** | All or nothing |
| **Consistency** | Rules are always kept |
| **Isolation** | Parallel transactions do not disturb each other |
| **Durability** | After `commit`, the data survives a crash |

By default JDBC is in **auto-commit** mode: every statement is saved at once. Turn it off to group statements:

```java
static void transfer(Connection con, int from, int to, BigDecimal amount) throws SQLException {
    String sql = "update account set balance = balance + ? where id = ?";
    boolean oldAutoCommit = con.getAutoCommit();
    con.setAutoCommit(false);
    try (PreparedStatement ps = con.prepareStatement(sql)) {
        ps.setBigDecimal(1, amount.negate());
        ps.setInt(2, from);
        ps.executeUpdate();
        ps.setBigDecimal(1, amount);
        ps.setInt(2, to);
        ps.executeUpdate();
        con.commit();                    // save both
    } catch (SQLException e) {
        con.rollback();                  // undo both
        throw e;
    } finally {
        con.setAutoCommit(oldAutoCommit);
    }
}
```

Tested with a table where `balance` must not be negative: moving 300 from 500 worked. Moving 900 more failed on the second update, and `rollback` also undid the first one:

```text
rolled back: ERROR: new row for relation "account" violates check constraint "account_balance_check"
account 1 = 200.00
account 2 = 400.00
```

**PostgreSQL detail:** after an error inside a transaction, every further command fails with `current transaction is aborted, commands ignored until end of transaction block`, until you call `rollback()`.

### Savepoints

Undo only part of a transaction:

```java
static void savepointDemo(Connection con) throws SQLException {
    con.setAutoCommit(false);
    try (Statement st = con.createStatement()) {
        st.executeUpdate("insert into emp(name) values ('sp1')");
        Savepoint sp = con.setSavepoint();
        st.executeUpdate("insert into emp(name) values ('sp2')");
        con.rollback(sp);                // only 'sp2' is undone
        con.commit();
    } finally {
        con.setAutoCommit(true);
    }
}
```

Spring later does this for you with `@Transactional`.

## 18. Getting Generated Keys

When the database creates the ID (`serial` or `identity`), ask for it:

```java
static int insertEmployee(Connection con, String name) throws SQLException {
    String sql = "insert into emp(name) values (?)";
    try (PreparedStatement ps = con.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
        ps.setString(1, name);
        ps.executeUpdate();
        try (ResultSet keys = ps.getGeneratedKeys()) {
            keys.next();
            return keys.getInt("id");
        }
    }
}
```

The table here is `create table emp(id serial primary key, name text);`.

## 19. CallableStatement: Stored Procedures and Functions

A **stored procedure** is code saved **inside the database**. `CallableStatement` calls it:

```sql
create procedure raise_marks(p_sid int, p_by int)
language sql as $$ update student set marks = marks + p_by where sid = p_sid $$;

create function count_students() returns int
language sql as $$ select count(*)::int from student $$;
```

```java
static int callExamples(Connection con) throws SQLException {
    try (CallableStatement cs = con.prepareCall("call raise_marks(?, ?)")) {
        cs.setInt(1, 1);
        cs.setInt(2, 2);
        cs.execute();
    }
    try (CallableStatement cs = con.prepareCall("{? = call count_students()}")) {
        cs.registerOutParameter(1, Types.INTEGER);
        cs.execute();
        return cs.getInt(1);
    }
}
```

`{? = call ...}` is JDBC's standard form for a function result. `registerOutParameter` says which `?` is a result and its type.

## 20. Scrollable and Updatable ResultSets

By default a `ResultSet` is **forward only**: `next()` only. Moving back fails:

```text
Operation requires a scrollable ResultSet, but this ResultSet is FORWARD_ONLY.
```

Ask for a scrollable one:

```java
static int lastStudentId(Connection con) throws SQLException {
    try (Statement st = con.createStatement(ResultSet.TYPE_SCROLL_INSENSITIVE, ResultSet.CONCUR_READ_ONLY);
         ResultSet rs = st.executeQuery("select sid from student order by sid")) {
        rs.last();
        return rs.getInt(1);
    }
}
```

| Type | Meaning |
|---|---|
| `TYPE_FORWARD_ONLY` | Only `next()`. Default and fastest |
| `TYPE_SCROLL_INSENSITIVE` | Move anywhere, does not see later changes |
| `TYPE_SCROLL_SENSITIVE` | Move anywhere, may see changes. PostgreSQL does not support it |
| `CONCUR_READ_ONLY` | Read only. Default |
| `CONCUR_UPDATABLE` | Change rows through the `ResultSet` |

| Moving method | Goes to |
|---|---|
| `next()`, `previous()` | Next, previous row |
| `first()`, `last()` | First, last row |
| `absolute(n)` | Row `n` |
| `getRow()` | Current row number |

With `CONCUR_UPDATABLE`: `rs.updateInt("marks", 66); rs.updateRow();`. Normally an `update` statement is clearer.

## 21. Metadata and Keeping the Password Safe

**Information about the database:**

```java
DatabaseMetaData md = con.getMetaData();
System.out.println(md.getDatabaseProductName() + " " + md.getDatabaseProductVersion());
System.out.println(md.getDriverName() + " " + md.getDriverVersion());
```

```text
PostgreSQL 18.4
PostgreSQL JDBC Driver 42.7.15
```

**Information about the columns of a result,** useful when you do not know them in advance:

```java
static void printColumns(ResultSet rs) throws SQLException {
    ResultSetMetaData m = rs.getMetaData();
    for (int i = 1; i <= m.getColumnCount(); i++) {
        System.out.println(m.getColumnName(i) + " " + m.getColumnTypeName(i));
    }
}
```

```text
sid int4
sname varchar
marks int4
```

### Password not in the code

Read it from an environment variable:

```java
static Connection connect() throws SQLException {
    String url = "jdbc:postgresql://localhost:5432/demo";
    String password = System.getenv("DB_PASSWORD");
    return DriverManager.getConnection(url, "postgres", password);
}
```

| Set it in | Command, before running Java |
|---|---|
| Linux | `export DB_PASSWORD=yourpassword` |
| PowerShell | `$env:DB_PASSWORD = "yourpassword"` |
| Command Prompt | `set DB_PASSWORD=yourpassword` |

These last only for that terminal. In VS Code, the `env` field in `launch.json` does the same. Spring Boot later reads it from `application.properties` or the environment.

## 22. SQLException and Common Errors

`SQLException` is a **checked** exception. Useful methods:

| Method | Gives |
|---|---|
| `getMessage()` | Text from the database |
| `getSQLState()` | Standard 5-character code |
| `getErrorCode()` | The database's own number (0 for PostgreSQL) |

```java
static String explain(SQLException e) {
    return switch (e.getSQLState()) {
        case "23505" -> "This ID already exists";
        case "42601" -> "SQL syntax error";
        case "3D000" -> "Database does not exist";
        case "28P01" -> "Wrong user name or password";
        default -> "Database error: " + e.getMessage();
    };
}
```

| Message | Reason |
|---|---|
| `No suitable driver found for jdbc:...` | Driver JAR not on the classpath, or a typo in the URL |
| `ClassNotFoundException: org.postgresql.Driver` | Same, found by `Class.forName` |
| `Connection to localhost:5432 refused` | Server not running, or wrong port |
| `FATAL: database "nodb" does not exist` | Wrong database name |
| `password authentication failed for user "postgres"` | Wrong password (not tested here) |
| `relation "students" does not exist` | Wrong table name |
| `syntax error at or near "selec"` | Wrong SQL |
| `duplicate key value violates unique constraint` | That primary key exists already |
| `ResultSet not positioned properly` | `next()` was not called |
| `The column index is out of range: 0` | Columns start at 1 |
| `No results were returned by the query` | `executeQuery` used for a change |

On Windows, check that PostgreSQL is running: Windows key → **Services** → `postgresql-x64-18`.

## 23. DAO: Organising JDBC Code

Real projects do not put SQL in `main`. A **DAO** (Data Access Object) class holds all database code for one table:

```java
record Student(int sid, String sname, int marks) { }

class StudentDao {
    private final String url, user, password;

    StudentDao(String url, String user, String password) {
        this.url = url;
        this.user = user;
        this.password = password;
    }

    private Connection connect() throws SQLException {
        return DriverManager.getConnection(url, user, password);
    }

    Optional<Student> findById(int sid) throws SQLException {
        String sql = "select sid, sname, marks from student where sid = ?";
        try (Connection con = connect(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, sid);
            try (ResultSet rs = ps.executeQuery()) {
                if (!rs.next()) return Optional.empty();
                return Optional.of(new Student(rs.getInt("sid"), rs.getString("sname"), rs.getInt("marks")));
            }
        }
    }

    List<Student> findAll() throws SQLException {
        List<Student> list = new ArrayList<>();
        try (Connection con = connect();
             PreparedStatement ps = con.prepareStatement("select sid, sname, marks from student order by sid");
             ResultSet rs = ps.executeQuery()) {
            while (rs.next())
                list.add(new Student(rs.getInt("sid"), rs.getString("sname"), rs.getInt("marks")));
        }
        return list;
    }

    boolean save(Student s) throws SQLException {
        String sql = "insert into student (sid, sname, marks) values (?, ?, ?)";
        try (Connection con = connect(); PreparedStatement ps = con.prepareStatement(sql)) {
            ps.setInt(1, s.sid());
            ps.setString(2, s.sname());
            ps.setInt(3, s.marks());
            return ps.executeUpdate() == 1;
        }
    }

    boolean delete(int sid) throws SQLException {
        try (Connection con = connect();
             PreparedStatement ps = con.prepareStatement("delete from student where sid = ?")) {
            ps.setInt(1, sid);
            return ps.executeUpdate() == 1;
        }
    }
}
```

This needs `import java.sql.*;` and `import java.util.*;`.

```java
StudentDao dao = new StudentDao(url, "postgres", System.getenv("DB_PASSWORD"));
dao.save(new Student(4, "Asha", 88));
System.out.println(dao.findAll());
```

Turning a row into an object, as `new Student(rs.getInt(...), ...)` does, is called **mapping**. It is the main job that Hibernate and Spring Data JPA do for you later.

## 24. Beyond Plain JDBC

**Connection pool.** Opening a connection is slow, about as slow as many queries. A pool keeps some connections open and lends them out. `con.close()` then gives the connection back instead of closing it. **HikariCP** is the common one, and Spring Boot uses it by default. You get connections from a `DataSource` instead of `DriverManager`.

| | Plain JDBC | Spring JDBC (`JdbcTemplate`) | Hibernate, Spring Data JPA |
|---|---|---|---|
| You write SQL | Yes | Yes | Mostly no |
| Opening, closing, exceptions | You | Done for you | Done for you |
| Row to object | By hand | A short `RowMapper` | Automatic |
| Notes | This file | [14_spring_jdbc.md](14_spring_jdbc.md) | [11_hibernate.md](11_hibernate.md), [15_spring_data_jpa.md](15_spring_data_jpa.md) |

All of them run JDBC underneath, so the errors in section 22 will appear there too.

## Quick Revision

| Term | One line |
|---|---|
| JDBC | Java's standard API for relational databases, `java.sql` |
| Driver | JAR from the database company that implements the JDBC interfaces |
| Type 4 driver | Pure Java, talks directly to the database |
| `Class.forName(driver)` | Loads the class, whose static block registers it. Automatic since JDBC 4.0 |
| `DriverManager` | Class that finds a driver for the URL and opens the connection |
| URL | `jdbc:postgresql://host:port/database` |
| `Connection` | Session with the database |
| `Statement` | Sends fixed SQL text |
| `PreparedStatement` | SQL with `?`, safe from injection |
| `CallableStatement` | Calls stored procedures and functions |
| `executeQuery` | `select`, returns a `ResultSet` |
| `executeUpdate` | Changes, returns the number of rows |
| `execute` | Anything, `true` if there is a `ResultSet` |
| `ResultSet` | Rows of a result, read with a cursor |
| `rs.next()` | Moves to the next row, `false` at the end |
| SQL injection | User input changes the SQL |
| Batch | Many commands in one trip |
| Transaction | All or nothing: `setAutoCommit(false)`, `commit`, `rollback` |
| DAO | Class that holds the database code for one table |
| Connection pool | Reuses open connections, HikariCP |

## Check Yourself

1. Why use a database instead of files?
2. Why are most JDBC types interfaces, and where are the classes?
3. What does `con.getClass().getName()` print with PostgreSQL, and what does it show?
4. What happens if the driver JAR is missing?
5. How does `Class.forName("org.postgresql.Driver")` register the driver?
6. Why does the code work without `Class.forName` today?
7. Name the seven steps.
8. What are the parts of `jdbc:postgresql://localhost:5432/demo`?
9. Which method do you use for `select`, and which for `update`?
10. `execute()` returned `false`. Did it fail?
11. Where is the cursor of a new `ResultSet`?
12. What do `getString(0)` and `getString(1)` do?
13. `getInt` returned `0`. How do you know whether the value was `NULL`?
14. Name three problems of building SQL with `+`.
15. Why does `PreparedStatement` stop SQL injection?
16. Can `?` stand for a table name?
17. Why use try-with-resources with JDBC?
18. What does `setAutoCommit(false)` change?
19. When do you call `rollback()`?
20. How do you get the ID that the database generated?
21. What is a connection pool for?

<details>
<summary>Answers</summary>

1. A database finds data fast, handles many users safely, checks rules and supports transactions.
2. So one API works with every database. The classes are in the driver JAR of each database.
3. `org.postgresql.jdbc.PgConnection`. The interface variable points to PostgreSQL's class: runtime polymorphism.
4. `No suitable driver found`, or `ClassNotFoundException` with `Class.forName`.
5. Loading the class runs its static block, which calls `DriverManager.registerDriver`.
6. Since JDBC 4.0, `DriverManager` finds drivers through `META-INF/services/java.sql.Driver` in the JAR.
7. Import, load and register, connect, create statement, execute, process the result, close.
8. Protocol `jdbc`, subprotocol `postgresql`, host `localhost`, port `5432`, database `demo`.
9. `executeQuery` and `executeUpdate`.
10. No. It means the result is not a `ResultSet`. Failures throw `SQLException`.
11. Before the first row.
12. `getString(0)` throws an exception, `getString(1)` reads the first column.
13. Call `rs.wasNull()` right after it, or read with `getObject`.
14. Hard to read, breaks with quotes like `O'Brien`, and allows SQL injection.
15. The values are sent separately and treated only as data.
16. No, only values.
17. It closes the connection and statements even when an exception happens.
18. Changes are not saved until you call `commit()`.
19. When a step of a transaction fails, to undo the steps before it.
20. `prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)` and then `getGeneratedKeys()`.
21. It keeps connections open and reuses them, because opening one is slow.

</details>
