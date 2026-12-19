# Spring JDBC

- **Video:** [starts at 38:55:14](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=140114s)
- **Lecturer's code:** not in `spring6yt` (it jumps from Part16 to Part18). The matching code is in the lecturer's course repo [navinreddy20/spring6-course](https://github.com/navinreddy20/spring6-course), folder **`4 Spring JDBC`**:

| Step | Adds |
|---|---|
| `4.2 Creating A Spring Jdbc Project` | Project with JDBC API + H2, `Student` model |
| `4.3 Student Service And Repo` | `StudentService`, `StudentRepo` (stub methods) |
| `4.4 Jdbctemplate` | `JdbcTemplate.update` for insert |
| `4.5 Schema And Data Files` | `schema.sql`, `data.sql` |
| `4.6 Rowmapper` | `RowMapper` (anonymous class → lambda) + `jdbc.query` |
| `4.7 Spring Jdbc Postgres` | Switch from H2 to PostgreSQL with `application.properties` |

- **Tested here with:** JDK 25, the lecturer's projects (Spring Boot 3.2.1), embedded H2, and PostgreSQL 18 (throwaway server on port 5499). An extra demo (sections 12–19) covers `JdbcTemplate` features beyond the course. All outputs are from real runs.

---

## 1. Plain JDBC vs Spring JDBC

The JDBC part ([07_jdbc.md](07_jdbc.md)) needed these steps for **every** query:

```java
Connection con = DriverManager.getConnection(url, user, pass);          // 1. connect
PreparedStatement ps = con.prepareStatement("insert into student values (?,?,?)");
ps.setInt(1, s.getRollNo());                                            // 2. bind
ps.setString(2, s.getName());
ps.setInt(3, s.getMarks());
int rows = ps.executeUpdate();                                          // 3. execute
ps.close();                                                             // 4. close everything
con.close();                                                            //    (try/finally, SQLException everywhere)
```

Spring JDBC (`JdbcTemplate`) does the same in one line:

```java
int rows = jdbc.update("insert into student(rollno,name,marks) values(?,?,?)",
                       s.getRollNo(), s.getName(), s.getMarks());
```

| Chore | Plain JDBC (you) | Spring JDBC (`JdbcTemplate`) |
|---|---|---|
| Load driver, open connection | `DriverManager.getConnection` | Taken from a **`DataSource`** (connection pool) |
| Create statement, bind `?` | `prepareStatement`, `setInt`… | Pass the values as arguments |
| Loop over `ResultSet` | `while (rs.next())` | You map **one row** (`RowMapper`); Spring loops |
| Close `ResultSet`/`Statement`/`Connection` | `try/finally` or try-with-resources | Always done for you |
| Checked `SQLException` | `throws SQLException` everywhere | Unchecked `DataAccessException` with meaningful subclasses |
| Transactions | `con.setAutoCommit(false)`, `commit`, `rollback` | `@Transactional` |
| SQL | You write it | **You still write it** (unlike Hibernate/JPA) |

**Template method pattern**: `JdbcTemplate` (`org.springframework.jdbc.core`, since Spring 1.0) runs the fixed steps (get connection → prepare → execute → handle exceptions → close) and calls **your** code only for the part that varies: the SQL, the parameters, and how to turn a row into an object (a *callback*). This is the same Inversion of Control idea from the Spring Framework part.

Where it sits:

```
Your Repo (@Repository)
      │  jdbc.update(...), jdbc.query(..., rowMapper)
      ▼
JdbcTemplate / NamedParameterJdbcTemplate / JdbcClient     (spring-jdbc)
      │
      ▼
DataSource  (HikariCP connection pool)                      (auto-configured by Spring Boot)
      │
      ▼
JDBC driver (h2 / postgresql)  ──►  Database
```

---

## 2. Creating the project (4.2)

**start.spring.io**: Maven, Java, Group `com.telusko`, Artifact `SpringJDBCEx`, dependencies:

| Initializr name | Artifact | Why |
|---|---|---|
| **JDBC API** | `spring-boot-starter-jdbc` | `spring-jdbc` (`JdbcTemplate`) + **HikariCP** connection pool + auto-configuration |
| **H2 Database** | `com.h2database:h2` (scope `runtime`) | In-memory database for learning; nothing to install |
| PostgreSQL Driver (4.7) | `org.postgresql:postgresql` (`runtime`) | Real database |

```xml
<parent>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-parent</artifactId>
    <version>3.2.1</version>
</parent>
<properties>
    <java.version>21</java.version>
</properties>
<dependencies>
    <dependency>
        <groupId>org.springframework.boot</groupId>
        <artifactId>spring-boot-starter-jdbc</artifactId>
    </dependency>
    <dependency>
        <groupId>com.h2database</groupId>
        <artifactId>h2</artifactId>
        <scope>runtime</scope>
    </dependency>
    <dependency>
        <groupId>org.postgresql</groupId>
        <artifactId>postgresql</artifactId>
        <scope>runtime</scope>
    </dependency>
    ...
</dependencies>
```

`runtime` scope: the driver isn't needed to compile your code (you only use `java.sql`/Spring interfaces), only to run it.

No web starter: this is a console app. `main` runs, prints, and the app exits.

---

## 3. The model: `Student` as a prototype bean (4.2)

```java
@Component
@Scope("prototype")
public class Student {

	//properties
	private int rollNo;
	private String name;
	private int marks;

	//getters and setters
	public int getRollNo() { return rollNo; }
	public void setRollNo(int rollNo) { this.rollNo = rollNo; }
	public String getName() { return name; }
	public void setName(String name) { this.name = name; }
	public int getMarks() { return marks; }
	public void setMarks(int marks) { this.marks = marks; }

	@Override
	public String toString() {
		return "Student [rollNo=" + rollNo + ", name=" + name + ", marks=" + marks + "]";
	}
}
```

The lecturer gets students from the container (`context.getBean(Student.class)`), so `@Scope("prototype")` makes each `getBean` return a **new** student (a singleton would give the same object every time, see the Spring Framework part, section 18). In real code, model/data objects are just created with `new Student()` (the `RowMapper` in section 9 does exactly that), and the `@Component` isn't needed.

---

## 4. Layers: service and repository (4.3)

```java
@Service
public class StudentService {

	private StudentRepo repo;

	public StudentRepo getRepo() { return repo; }

	@Autowired
	public void setRepo(StudentRepo repo) {     // setter injection
		this.repo = repo;
	}

	public void addStudent(Student s) {
		repo.save(s);
	}

	public List<Student> getStudents() {
		return repo.findAll();
	}
}

@Repository                                     // data-access layer
public class StudentRepo {

	public void save(Student s) {
		System.out.println("Added");              // stub for now
	}

	public List<Student> findAll() {
		List<Student> students = new ArrayList<>();
		return students;
	}
}
```

```java
@SpringBootApplication
public class Application {
	public static void main(String[] args) {
		ApplicationContext context = SpringApplication.run(Application.class, args);
		Student s = context.getBean(Student.class);
		s.setRollNo(101);
		s.setName("Navin");
		s.setMarks(78);
		StudentService service = context.getBean(StudentService.class);
		service.addStudent(s);

		List<Student> students = service.getStudents();
		System.out.println(students);
	}
}
```

`@Repository` (a `@Component` stereotype) marks the data layer. It also turns on **exception translation** for that class (section 18).

---

## 5. `DataSource` and HikariCP: where the connection comes from

With `spring-boot-starter-jdbc` on the classpath, Spring Boot **auto-configures**:

| Bean | Type | Configured from |
|---|---|---|
| `dataSource` | `com.zaxxer.hikari.HikariDataSource` | `spring.datasource.*` properties, or an embedded DB if none |
| `jdbcTemplate` | `JdbcTemplate` | the `DataSource` |
| `namedParameterJdbcTemplate` | `NamedParameterJdbcTemplate` | the `JdbcTemplate` |
| `jdbcClient` (Boot 3.2+) | `JdbcClient` | the `NamedParameterJdbcTemplate` |
| `transactionManager` | `DataSourceTransactionManager` | the `DataSource` |

Real check: `context.getBean(DataSource.class).getClass()` → `com.zaxxer.hikari.HikariDataSource`.

**`javax.sql.DataSource`** (JDK interface, since Java 1.4) is the modern replacement for `DriverManager`: code asks it for a connection and doesn't know the URL, user or pool details.

**Connection pool**: opening a database connection is slow (network + login). A pool opens a few connections once and **lends them out**; `close()` returns the connection to the pool instead of really closing it. **HikariCP** is Spring Boot's default pool (10 connections by default, `spring.datasource.hikari.maximum-pool-size`).

The log shows it:

```
HikariPool-1 - Starting...
HikariPool-1 - Added connection conn0: url=jdbc:h2:mem:4668e595-8a30-4952-86eb-87c33a4ca706 user=SA
HikariPool-1 - Start completed.
...
HikariPool-1 - Shutdown initiated...
HikariPool-1 - Shutdown completed.
```

With **no `spring.datasource.url`** and H2 on the classpath (steps 4.2–4.6 have an empty `application.properties`), Boot creates an **embedded in-memory database** with a random name (`jdbc:h2:mem:<uuid>`), user `SA`, empty password. It's gone when the app stops, so every run starts empty.

Fixed H2 settings, and the H2 web console (needs a web app):

```properties
spring.datasource.url=jdbc:h2:mem:telusko      # or jdbc:h2:file:./data/telusko to keep data on disk
spring.datasource.username=sa
spring.datasource.password=
spring.h2.console.enabled=true                 # then open http://localhost:8080/h2-console
```

---

## 6. `JdbcTemplate.update`: insert (4.4)

```java
@Repository
public class StudentRepo {

	private JdbcTemplate jdbc;

	public JdbcTemplate getJdbc() { return jdbc; }

	@Autowired
	public void setJdbc(JdbcTemplate jdbc) {     // Spring Boot already made this bean
		this.jdbc = jdbc;
	}

	public void save(Student s) {
		String sql = "insert into student(rollno,name,marks) values(?,?,?)";
		int rows = jdbc.update(sql, s.getRollNo(), s.getName(), s.getMarks());
		System.out.println(rows);
	}
	...
}
```

- `update(String sql, Object... args)`: for INSERT, UPDATE, DELETE. The `?` are filled in order from `args` (a `PreparedStatement` underneath, so it's safe from SQL injection). Returns the **number of rows affected**.
- You never create the `JdbcTemplate`: it's injected (setter injection here; constructor injection works the same).

Running step 4.4 as committed:

```
Started Application in 1.062 seconds
HikariPool-1 - Starting...
HikariPool-1 - Added connection conn0: url=jdbc:h2:mem:4668e595-... user=SA
Caused by: org.springframework.jdbc.BadSqlGrammarException: PreparedStatementCallback; bad SQL grammar [insert into student(rollno,name,marks) values(?,?,?)]
Caused by: org.h2.jdbc.JdbcSQLSyntaxErrorException: Table "STUDENT" not found (this database is empty); SQL statement:
```

The in-memory database is empty: nobody created the `student` table. Step 4.5 fixes this. Notice the pool started **after** "Started Application": Hikari connects lazily, on the first query.

---

## 7. `schema.sql` and `data.sql` (4.5)

Spring Boot runs SQL scripts from `src/main/resources/` at startup:

`schema.sql` (structure):

```sql
create table student(
rollno int primary key,
name varchar(50),
marks int
);
```

`data.sql` (rows):

```sql
insert into student (rollno,name,marks) values(101,'Kiran',79);
insert into student (rollno,name,marks) values(102,'Harsh',68);
insert into student (rollno,name,marks) values(103,'Sushil',82);
```

Step 4.5 output (insert works; `findAll` is still the stub):

```
HikariPool-1 - Added connection conn0: url=jdbc:h2:mem:fc80dc7a-... user=SA
Started Application in 1.324 seconds
1affected
[]
```

Rules (Spring Boot "SQL initialization", `spring.sql.init.*`):

| Property | Default | Meaning |
|---|---|---|
| `spring.sql.init.mode` | **`embedded`** | Run scripts only for embedded DBs (H2, HSQLDB, Derby). `always` = any DB; `never` = never |
| `spring.sql.init.schema-locations` | `classpath:schema.sql` | Schema script(s) |
| `spring.sql.init.data-locations` | `classpath:data.sql` | Data script(s) |
| `spring.sql.init.platform` | `all` | Also runs `schema-${platform}.sql` / `data-${platform}.sql` (e.g. `schema-postgresql.sql`) |
| `spring.sql.init.continue-on-error` | `false` | Keep starting even if a statement fails |

Order: `schema.sql` first, then `data.sql`, both before your code runs. (With JPA/Hibernate also present, `data.sql` runs **before** Hibernate creates tables unless you set `spring.jpa.defer-datasource-initialization=true`; that matters in the Spring Data JPA part.)

---

## 8. `RowMapper`: reading rows into objects (4.6)

`jdbc.query(sql, rowMapper)` runs a SELECT, and for **each row** calls your `RowMapper`, which turns the current row into one object. Spring collects the results into a `List`.

`RowMapper<T>` (`org.springframework.jdbc.core`, since Spring 1.0) is a **functional interface** with one method:

```java
T mapRow(ResultSet rs, int rowNum) throws SQLException;
```

The lecturer's path, from anonymous class to lambda (both in the repo):

```java
//without lambda expression
public List<Student> findAll() {
	String sql = "select * from student";
	RowMapper<Student> mapper = new RowMapper<Student>() {
		@Override
		public Student mapRow(ResultSet rs, int rowNum) throws SQLException {
			Student s = new Student();
			s.setRollNo(rs.getInt("rollno"));
			s.setName(rs.getString("name"));
			s.setMarks(rs.getInt("marks"));
			return s;
		}
	};
	return jdbc.query(sql, mapper);
}

//with lambda expression
public List<Student> findAll() {
	String sql = "select * from student";
	RowMapper<Student> mapper = (rs, rowNum) -> {
		Student s = new Student();
		s.setRollNo(rs.getInt("rollno"));
		s.setName(rs.getString("name"));
		s.setMarks(rs.getInt("marks"));
		return s;
	};
	return jdbc.query(sql, mapper);
}
```

Even shorter, passing the lambda directly:

```java
return jdbc.query("select * from student",
        (rs, rowNum) -> new Student(rs.getInt("rollno"), rs.getString("name"), rs.getInt("marks")));  // if Student had that constructor
```

- `rs` is already positioned on the current row: **don't call `rs.next()`** in a `RowMapper`; Spring does the loop.
- `rowNum` is the 0-based row index (rarely needed).

Step 4.6 output:

```
1affected
[Student [rollNo=101, name=Kiran, marks=79], Student [rollNo=102, name=Harsh, marks=68], Student [rollNo=103, name=Sushil, marks=82], Student [rollNo=104, name=Navin, marks=78]]
```

(101–103 from `data.sql`, 104 inserted by `main`.)

C++ comparison: it's like passing a lambda to `std::transform` over the rows; the library iterates, your lambda converts one element.

---

## 9. Switching to PostgreSQL (4.7)

Only configuration changes; the repository code stays the same:

```properties
spring.datasource.url=jdbc:postgresql://localhost:5432/telusko
spring.datasource.username=postgres
spring.datasource.password=Lumia@540
spring.datasource.driver-class-name=org.postgresql.Driver
```

(Use your own password. `driver-class-name` is optional: Boot works it out from the URL.)

Create the database first (pgAdmin, or `psql`):

```bash
# Linux
sudo -u postgres psql -c "create database telusko"
```
```bat
:: Command Prompt
"C:\Program Files\PostgreSQL\18\bin\psql" -U postgres -c "create database telusko"
```
```powershell
# PowerShell
& "C:\Program Files\PostgreSQL\18\bin\psql.exe" -U postgres -c "create database telusko"
```

Tested on a fresh `telusko` database:

| Run | Result |
|---|---|
| **A. As committed** | `PSQLException: ERROR: relation "student" does not exist`: `schema.sql`/`data.sql` were **not** run, because `spring.sql.init.mode` defaults to `embedded` and PostgreSQL isn't embedded. (In the video the table must already exist, created by hand.) |
| **B.** Add `spring.sql.init.mode=always`, first run | Works: `1affected` and all four students |
| **C.** Same, second run | `ScriptStatementFailedException ... ERROR: relation "student" already exists`: unlike the in-memory H2, PostgreSQL **keeps** the table, and the script tries to create it again |
| **D.** Scripts made repeatable (below) | Scripts pass; then the app's own insert of 104 fails: `org.springframework.dao.DuplicateKeyException ... duplicate key value violates unique constraint "student_pkey"` |

Repeatable scripts (PostgreSQL syntax):

```sql
-- schema.sql
create table if not exists student(
rollno int primary key,
name varchar(50),
marks int
);
-- data.sql
insert into student (rollno,name,marks) values(101,'Kiran',79) on conflict (rollno) do nothing;
```

Final table:

```
 rollno |  name  | marks
--------+--------+-------
    101 | Kiran  |    79
    102 | Harsh  |    68
    103 | Sushil |    82
    104 | Navin  |    78
```

Run D shows **exception translation**: PostgreSQL's `PSQLException` (SQLState 23505) arrived as Spring's `DuplicateKeyException`, a database-independent exception you can catch.

For real projects use a migration tool (**Flyway** or **Liquibase**): numbered scripts (`V1__create_student.sql`, `V2__add_email.sql`) that run once each and are tracked in a history table.

> Small trap hit while testing: the lecturer's `application.properties` has **no newline at the end**. Appending a line with a script (`echo ... >> file`) glued it onto the last line, giving `Cannot load driver class: org.postgresql.Driverspring.sql.init.mode=always`. Editors usually add the newline; scripts don't.

---

## 10. `JdbcTemplate` methods at a glance

| Method | Use | Returns |
|---|---|---|
| `update(sql, args...)` | INSERT / UPDATE / DELETE | rows affected (`int`) |
| `update(PreparedStatementCreator, KeyHolder)` | INSERT and get the generated id | rows; key in `KeyHolder` |
| `batchUpdate(sql, List<Object[]>)` | Many inserts/updates in one go | `int[]` per statement |
| `query(sql, RowMapper, args...)` | SELECT many rows → objects | `List<T>` |
| `queryForObject(sql, RowMapper, args...)` | SELECT exactly one row → object | `T` (exception if 0 or >1 rows) |
| `queryForObject(sql, Class, args...)` | SELECT one value (`count(*)`, `max(marks)`) | `Integer`, `String`… |
| `queryForList(sql, args...)` | SELECT rows as maps | `List<Map<String,Object>>` |
| `queryForList(sql, Class, args...)` | SELECT one column | `List<String>`… |
| `queryForStream(sql, RowMapper, args...)` | Stream large results (close the stream!) | `Stream<T>` |
| `query(sql, ResultSetExtractor)` | You handle the whole `ResultSet` (e.g. build parent/children) | anything |
| `query(sql, RowCallbackHandler)` | Process each row without collecting (e.g. write to a file) | `void` |
| `execute(sql)` | DDL: `create table`, `drop table` | `void` |

---

## 11. More ways to map rows

From a demo run on H2 with the course data (101 Kiran 79, 102 Harsh 68, 103 Sushil 82):

**`BeanPropertyRowMapper`**: maps columns to setters by name (`rollno` → `setRollNo`, case-insensitive, `roll_no` also matches). No mapping code:

```java
Student s = jdbc.queryForObject("select * from student where rollno = ?",
        new BeanPropertyRowMapper<>(Student.class), 102);
// Student [rollNo=102, name=Harsh, marks=68]
```

**`DataClassRowMapper`** (Spring 5.3): same idea for **records** / constructor-based classes:

```java
public record StudentView(int rollNo, String name, int marks) { }

List<StudentView> top = jdbc.query("select * from student where marks > ? order by marks desc",
        new DataClassRowMapper<>(StudentView.class), 70);
// StudentView[rollNo=103, name=Sushil, marks=82]
// StudentView[rollNo=101, name=Kiran, marks=79]
```

**`queryForList`**: no class at all, each row is a `Map`:

```java
jdbc.queryForList("select rollno, name from student order by rollno");
// [{ROLLNO=101, NAME=Kiran}, {ROLLNO=102, NAME=Harsh}, {ROLLNO=103, NAME=Sushil}]
```

(H2 returns column names in uppercase; PostgreSQL in lowercase.)

| Mapper | Write code? | Works with | Speed |
|---|---|---|---|
| Your own `RowMapper` lambda | yes | anything | fastest, explicit |
| `BeanPropertyRowMapper` | no | classes with no-arg constructor + setters | slower (reflection) |
| `DataClassRowMapper` | no | records / constructor classes | slower (reflection) |
| `queryForList` | no | maps | no type safety |

---

## 12. Single results: `queryForObject`

```java
Integer count = jdbc.queryForObject("select count(*) from student", Integer.class);   // count = 3
```

`queryForObject` expects **exactly one row**. With no row:

```java
jdbc.queryForObject("select * from student where rollno = ?", new BeanPropertyRowMapper<>(Student.class), 999);
// EmptyResultDataAccessException: Incorrect result size: expected 1, actual 0
```

Handle "maybe not found" by catching `EmptyResultDataAccessException` and returning `Optional.empty()`, or use `query(...)` and check the list, or `JdbcClient...optional()` (section 15).

---

## 13. `update`, `delete` and `batchUpdate`

```java
int up  = jdbc.update("update student set marks = marks + 5 where marks < ?", 80);
int del = jdbc.update("delete from student where rollno = ?", 999);
// updated 2, deleted 0         ← use the count to detect "not found" (return 404 in a REST API)

int[] res = jdbc.batchUpdate("insert into student values (?,?,?)",
        List.of(new Object[]{105, "Asha", 91}, new Object[]{106, "Ravi", 55}));
// batch results [1, 1]
```

`batchUpdate` sends many statements in one round trip (JDBC `addBatch`/`executeBatch`): much faster for bulk inserts.

---

## 14. `NamedParameterJdbcTemplate`: names instead of `?`

With many parameters, `?` positions are easy to mix up. Named parameters:

```java
NamedParameterJdbcTemplate named = context.getBean(NamedParameterJdbcTemplate.class);   // or inject it
List<String> names = named.queryForList(
        "select name from student where marks between :lo and :hi order by name",
        new MapSqlParameterSource().addValue("lo", 60).addValue("hi", 85),
        String.class);
// [Harsh, Kiran, Sushil]
```

Parameters can also come from a `Map` or from an object's getters (`new BeanPropertySqlParameterSource(student)` → `:rollNo`, `:name`, `:marks`).

---

## 15. `JdbcClient`: the modern fluent API (Spring 6.1, Boot 3.2+)

One fluent API that supports both `?` and `:named` parameters and maps rows automatically:

```java
JdbcClient client = context.getBean(JdbcClient.class);      // auto-configured; inject it in real code

List<StudentView> all = client.sql("select * from student where marks >= :m order by rollno")
        .param("m", 80)
        .query(StudentView.class)          // automatic mapping into a record/class
        .list();
// [StudentView[rollNo=101, name=Kiran, marks=84], StudentView[rollNo=103, name=Sushil, marks=82], StudentView[rollNo=105, name=Asha, marks=91]]

Optional<StudentView> one = client.sql("select * from student where rollno = ?")
        .param(999)
        .query(StudentView.class)
        .optional();
// Optional.empty           ← no exception for "not found"

client.sql("insert into student values (:r, :n, :m)")
        .param("r", 107).param("n", "Meena").param("m", 77)
        .update();
```

Other endings: `.single()` (exactly one), `.set()`, `.stream()`, `.query((rs, n) -> ...)` with your own mapper, `.paramSource(object)` for getters.

---

## 16. Getting a generated id: `KeyHolder`

When the database generates the primary key (identity/serial), read it back after the insert:

```java
jdbc.execute("create table course (id int generated by default as identity primary key, title varchar(50))");

KeyHolder kh = new GeneratedKeyHolder();
jdbc.update(con -> {
    PreparedStatement ps = con.prepareStatement("insert into course(title) values (?)", Statement.RETURN_GENERATED_KEYS);
    ps.setString(1, "Spring JDBC");
    return ps;
}, kh);
System.out.println("new course id = " + kh.getKey());      // new course id = 1
```

The lambda is a `PreparedStatementCreator` (another callback). Alternatives: `SimpleJdbcInsert` (`withTableName("course").usingGeneratedKeyColumns("id").executeAndReturnKey(map)`), `JdbcClient.sql(...).update(keyHolder)`, or PostgreSQL's `insert ... returning id` with `queryForObject`.

---

## 17. Exception translation: `DataAccessException`

Plain JDBC throws one checked `SQLException` for everything, with vendor-specific codes. Spring converts (translates) it into an **unchecked** hierarchy that means the same on every database:

```
RuntimeException
└── DataAccessException                          (org.springframework.dao)
    ├── NonTransientDataAccessException
    │   ├── DataIntegrityViolationException
    │   │   └── DuplicateKeyException            ← primary key / unique violation
    │   ├── BadSqlGrammarException               ← wrong table/column, SQL typo  (spring-jdbc)
    │   ├── EmptyResultDataAccessException       ← queryForObject found 0 rows
    │   │   (extends IncorrectResultSizeDataAccessException)
    │   └── PermissionDeniedDataAccessException
    ├── TransientDataAccessException
    │   └── QueryTimeoutException, CannotAcquireLockException, ...
    └── DataAccessResourceFailureException        ← database down / connection failed
```

Real results:

```java
jdbc.update("insert into student values (?,?,?)", 101, "Again", 1);
// org.springframework.dao.DuplicateKeyException       (H2; same class on PostgreSQL in section 9)

jdbc.query("select * from studnt", new BeanPropertyRowMapper<>(Student.class));
// org.springframework.jdbc.BadSqlGrammarException
```

Benefits: no `throws SQLException` everywhere; you can catch `DuplicateKeyException` to return 409 Conflict in a REST API, and the code doesn't change if the database does. The original `SQLException` is kept as the cause.

---

## 18. Transactions with `@Transactional`

Several statements that must succeed or fail **together** (transfer money: debit + credit) need a transaction. Each `jdbc.update` on its own auto-commits.

```java
@Service
public class TxService {
    private final JdbcTemplate jdbc;
    public TxService(JdbcTemplate jdbc) { this.jdbc = jdbc; }

    public void addTwoNoTx() {
        jdbc.update("insert into student values (?,?,?)", 201, "Asha", 90);
        jdbc.update("insert into student values (?,?,?)", 101, "Duplicate", 0);   // fails: 101 exists
    }

    @Transactional
    public void addTwoTx() {
        jdbc.update("insert into student values (?,?,?)", 301, "Ravi", 88);
        jdbc.update("insert into student values (?,?,?)", 101, "Duplicate", 0);   // fails: 101 exists
    }
}
```

Real result (both methods threw `DuplicateKeyException` on the second insert):

```
201 saved? 1        ← without @Transactional: the first insert stayed (half-done work)
301 saved? 0        ← with @Transactional: rolled back, nothing saved
TxService class: TxService$$SpringCGLIB$$0
```

- `@Transactional` (`org.springframework.transaction.annotation`) begins a transaction before the method, **commits** if it returns normally and **rolls back** on a `RuntimeException` (checked exceptions do **not** roll back unless you add `rollbackFor = Exception.class`).
- It works through a **proxy**: the class name `TxService$$SpringCGLIB$$0` shows Spring generated a subclass that wraps the method in begin/commit/rollback (the "after init" `BeanPostProcessor` from the bean lifecycle).
- Consequence: calling a `@Transactional` method from **another method of the same class** (`this.addTwoTx()`) skips the proxy, so there's no transaction. Call it from another bean.
- Spring Boot auto-configures the `DataSourceTransactionManager` that does the real work (`con.setAutoCommit(false)`, `commit`, `rollback`, exactly what you wrote by hand in the JDBC part).
- `@Transactional(readOnly = true)` for read-only work; `propagation` and `isolation` attributes for advanced cases.

---

## 19. Plain JDBC vs Spring JDBC vs JPA

| | Plain JDBC | Spring JDBC | Hibernate / Spring Data JPA |
|---|---|---|---|
| You write SQL | yes | **yes** | no (generated), JPQL optional |
| Boilerplate (connect, close, loop) | lots | none | none |
| Mapping rows ↔ objects | manual | `RowMapper` / auto mappers | automatic (annotations) |
| Exceptions | checked `SQLException` | unchecked `DataAccessException` | unchecked (same hierarchy in Spring) |
| Caching, dirty checking, lazy loading | no | no | yes |
| Control over SQL / performance | full | full | less (watch N+1) |
| Good for | learning, tiny tools | reports, complex SQL, batch jobs, simple CRUD | domain models with relationships, standard CRUD |

Many real projects use both: JPA for normal CRUD and `JdbcTemplate`/`JdbcClient` for heavy queries.

---

## 20. Running the projects

From the project folder (they include the Maven wrapper):

```bash
# Linux / macOS
./mvnw spring-boot:run
```
```bat
:: Command Prompt
mvnw spring-boot:run
```
```powershell
# PowerShell
.\mvnw spring-boot:run
```

Or **Run** on `Application.main` in the IDE (the lecturer uses Eclipse/STS here: the repo has `.project`/`.classpath`-style files and tab-indented code). The app prints its output and exits; that's expected without a web starter.

---

## 21. Common errors

| Error | Cause | Fix |
|---|---|---|
| `Table "STUDENT" not found (this database is empty)` (H2) | No `schema.sql` / table never created | Add `schema.sql` (step 4.5) |
| `relation "student" does not exist` (PostgreSQL) | Scripts don't run for non-embedded DBs | Create the table, or `spring.sql.init.mode=always` |
| `relation "student" already exists` | `mode=always` re-runs `create table` on a persistent DB | `create table if not exists`, or a migration tool |
| `DuplicateKeyException` | Same primary key inserted again | Check first, use upsert (`on conflict`), or catch and report |
| `EmptyResultDataAccessException: Incorrect result size: expected 1, actual 0` | `queryForObject` found no row | Catch it, use `query` or `JdbcClient...optional()` |
| `BadSqlGrammarException` | SQL typo, wrong table/column | Fix the SQL |
| `Cannot load driver class: org.postgresql.Driver...` | Driver missing from pom, or broken property line | Add `postgresql` dependency; check the properties file |
| `Failed to configure a DataSource: 'url' attribute is not specified and no embedded datasource could be configured` | `spring-boot-starter-jdbc` but no URL and no H2 | Set `spring.datasource.url` or add H2 |
| `password authentication failed for user "postgres"` | Wrong password | Fix `spring.datasource.password` |
| `Connection refused` | PostgreSQL not running / wrong port | Start it; check URL |
| Fields `0`/`null` after query | Column names don't match the mapper (`roll_no` vs `rollno`) | Fix `rs.getXxx("column")` or use aliases `select roll_no as rollno` |
| Half the data saved after an error | No transaction | `@Transactional` on the service method |

---

## Quick Revision

| Topic | Key point |
|---|---|
| Spring JDBC | `spring-jdbc` module; you write SQL, Spring does connections, statements, loops, closing, exceptions |
| Starter | `spring-boot-starter-jdbc` = spring-jdbc + HikariCP + auto-config; plus a driver (H2/PostgreSQL) |
| Template pattern | `JdbcTemplate` runs fixed steps and calls your callbacks (SQL, params, `RowMapper`) |
| `DataSource` | Gives connections; Boot makes a `HikariDataSource` (pool, 10 connections by default) |
| Embedded H2 | No URL + H2 on classpath → `jdbc:h2:mem:<uuid>`, user SA, empty each run |
| `@Repository` | Data-layer stereotype; enables exception translation |
| `update(sql, args...)` | INSERT/UPDATE/DELETE; returns rows affected |
| `schema.sql` / `data.sql` | Run at startup; default only for embedded DBs (`spring.sql.init.mode=embedded`) |
| PostgreSQL | `spring.datasource.url/username/password`; scripts need `mode=always` and must be repeatable |
| `RowMapper` | `mapRow(rs, rowNum)` maps ONE row; anonymous class → lambda; Spring loops |
| `query` | SELECT → `List<T>` |
| `queryForObject` | Exactly one row/value; 0 rows → `EmptyResultDataAccessException` |
| Auto mappers | `BeanPropertyRowMapper` (setters), `DataClassRowMapper` (records), `queryForList` (maps) |
| `batchUpdate` | Many statements in one round trip |
| `NamedParameterJdbcTemplate` | `:name` parameters with `MapSqlParameterSource` |
| `JdbcClient` | Spring 6.1 fluent API: `.sql().param().query(Class).list()/optional()/single()`, `.update()` |
| `KeyHolder` | Read generated ids after insert |
| `DataAccessException` | Unchecked, DB-independent: `DuplicateKeyException`, `BadSqlGrammarException`, `EmptyResultDataAccessException` |
| `@Transactional` | All-or-nothing; rollback on RuntimeException; works through a proxy (no self-invocation) |
| Spring JDBC vs JPA | JDBC: you write SQL, full control; JPA: generated SQL, mapping, caching |

---

## Check Yourself

1. Which plain-JDBC chores does `JdbcTemplate` take over, and which one is still yours?
<details><summary>Answer</summary>It gets/returns connections, creates and closes statements and result sets, binds parameters, loops over rows, handles transactions with `@Transactional`, and translates exceptions. You still write the SQL (and how a row becomes an object).</details>

2. What is the template method pattern, and where do you see it in Spring JDBC?
<details><summary>Answer</summary>A class runs a fixed algorithm and calls user-supplied code only for the varying steps. `JdbcTemplate` runs connect → prepare → execute → close and calls your callbacks: the SQL and arguments, a `RowMapper`, a `PreparedStatementCreator`.</details>

3. What does `spring-boot-starter-jdbc` bring, and which beans does Boot auto-configure?
<details><summary>Answer</summary>`spring-jdbc`, the HikariCP pool and auto-configuration. Beans: `DataSource` (HikariDataSource), `JdbcTemplate`, `NamedParameterJdbcTemplate`, `JdbcClient`, and a `DataSourceTransactionManager`.</details>

4. What is a connection pool, and why use one?
<details><summary>Answer</summary>A set of already-open database connections that are lent out and returned (`close()` returns to the pool). Opening a connection is slow, so reusing them makes each query much cheaper. HikariCP is Boot's default.</details>

5. Steps 4.2–4.6 have an empty `application.properties`. Which database do they use, and what happens to the data after the run?
<details><summary>Answer</summary>An embedded in-memory H2 database that Boot creates automatically (`jdbc:h2:mem:<random uuid>`, user SA). It disappears when the app stops, so each run starts empty.</details>

6. Why did step 4.4 fail, and with which exception?
<details><summary>Answer</summary>The in-memory database had no `student` table. `BadSqlGrammarException`, caused by H2's `Table "STUDENT" not found (this database is empty)`. Step 4.5 adds `schema.sql` to create it.</details>

7. What does `jdbc.update(...)` return, and how could a REST API use it?
<details><summary>Answer</summary>The number of rows affected. For UPDATE/DELETE, 0 means the id didn't exist, so the API can return 404 instead of silently succeeding.</details>

8. When does Spring Boot run `schema.sql` and `data.sql`, and why didn't step 4.7 run them on PostgreSQL?
<details><summary>Answer</summary>At startup, schema first then data, but by default only for embedded databases (`spring.sql.init.mode=embedded`). PostgreSQL isn't embedded, so nothing ran and the insert failed with `relation "student" does not exist`. Set `spring.sql.init.mode=always` or create the table yourself.</details>

9. With `mode=always`, the second run failed. Why, and how do you make the scripts safe to re-run?
<details><summary>Answer</summary>PostgreSQL keeps the table, so `create table student` fails with "already exists". Use `create table if not exists` and inserts that ignore duplicates (`on conflict (rollno) do nothing`), or use a migration tool like Flyway.</details>

10. Write a `RowMapper<Student>` as an anonymous class and as a lambda. Why must you not call `rs.next()` inside it?
<details><summary>Answer</summary>Anonymous: `new RowMapper<Student>() { public Student mapRow(ResultSet rs, int rowNum) throws SQLException { Student s = new Student(); s.setRollNo(rs.getInt("rollno")); ...; return s; } }`. Lambda: `(rs, rowNum) -> { Student s = new Student(); ...; return s; }`. Spring already moves the cursor and calls `mapRow` once per row; calling `next()` would skip rows.</details>

11. `query` vs `queryForObject`: when do you use each, and what happens with 0 rows?
<details><summary>Answer</summary>`query` returns a `List` (empty for 0 rows). `queryForObject` expects exactly one row or value and throws `EmptyResultDataAccessException` for 0 rows (`IncorrectResultSizeDataAccessException` for more than 1).</details>

12. How can you avoid writing a `RowMapper` at all?
<details><summary>Answer</summary>`new BeanPropertyRowMapper<>(Student.class)` (column names → setters), `new DataClassRowMapper<>(StudentView.class)` (records/constructors), `queryForList` (maps), or `JdbcClient...query(Student.class)`.</details>

13. Rewrite `select name from student where marks between ? and ?` with named parameters.
<details><summary>Answer</summary>`namedJdbc.queryForList("select name from student where marks between :lo and :hi", new MapSqlParameterSource().addValue("lo", 60).addValue("hi", 85), String.class)`, or with `JdbcClient`: `client.sql(...).param("lo", 60).param("hi", 85).query(String.class).list()`.</details>

14. How does `JdbcClient` handle "maybe no row" better than `queryForObject`?
<details><summary>Answer</summary>`.query(Type.class).optional()` returns `Optional.empty()` instead of throwing (tested with rollno 999).</details>

15. How do you get the id the database generated for a new row?
<details><summary>Answer</summary>Pass a `GeneratedKeyHolder` to `jdbc.update(PreparedStatementCreator, keyHolder)` with a statement prepared with `Statement.RETURN_GENERATED_KEYS`, then `keyHolder.getKey()`. Alternatives: `SimpleJdbcInsert.executeAndReturnKey`, `insert ... returning id`.</details>

16. What is exception translation? Give two exceptions you saw.
<details><summary>Answer</summary>Spring converts vendor-specific checked `SQLException`s into its unchecked, database-independent `DataAccessException` hierarchy. Seen: `DuplicateKeyException` (duplicate primary key, both H2 and PostgreSQL) and `BadSqlGrammarException` (wrong table name), plus `EmptyResultDataAccessException`.</details>

17. In the transaction demo, why was 201 saved but 301 not?
<details><summary>Answer</summary>`addTwoNoTx` had no transaction, so its first insert auto-committed before the second failed. `addTwoTx` was `@Transactional`, so the `DuplicateKeyException` (a RuntimeException) rolled back both inserts.</details>

18. Why did `tx.getClass()` print `TxService$$SpringCGLIB$$0`, and what pitfall follows from it?
<details><summary>Answer</summary>Spring wraps `@Transactional` beans in a generated proxy subclass that starts and ends transactions around the method. Calling the method from inside the same class (`this.method()`) bypasses the proxy, so no transaction is started.</details>

19. When would you choose Spring JDBC over Spring Data JPA?
<details><summary>Answer</summary>When you want full control of the SQL: reports, complex joins/aggregations, batch/bulk jobs, tuning performance, or a simple app without a domain model. JPA fits object models with relationships and standard CRUD; many apps use both.</details>

20. Why does the lecturer put `@Scope("prototype")` on `Student`, and what would happen with the default scope?
<details><summary>Answer</summary>He gets students with `context.getBean(Student.class)`; prototype gives a new object each time. With the default singleton, every `getBean` would return the same object, so changing one "student" would change them all. Normally you'd just use `new Student()`.</details>
