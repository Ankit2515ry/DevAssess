# Spring Data JPA

- **Video:** [starts at 39:24:38](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=141878s)
- **Lecturer's code:** two repos cover this part.

| Repo / folder | What it shows |
|---|---|
| [spring6-course](https://github.com/navinreddy20/spring6-course) → `9 Spring DataJPA/9.3 … 9.7` | Console app: `Student` entity + `StudentRepo extends JpaRepository` on **PostgreSQL**: save, findAll, findById, query methods, update, delete |
| `spring6-course` → `9 Spring DataJPA/9.8 … 9.10` | The Job app (REST) moved from an in-memory list to JPA; `load` endpoint; search by keyword |
| [spring6yt](https://github.com/navinreddy20/spring6yt) → `Part18-Spring Data JPA and H2 Setup`, `Part19-Spring Data JPA with JpaRepository` | The Product REST API from [13_spring_boot_rest_api.md](13_spring_boot_rest_api.md) moved from an `ArrayList` to JPA with **H2** |

- **Tested here with:** JDK 25, the lecturer's projects as committed (Spring Boot 3.2.1 → Spring Data JPA 3.2, **Hibernate 6.4.1**; Part19 uses Boot 3.3.2), a throwaway PostgreSQL 18 server (port 5499) and H2. An extra demo (sections 10–17) covers features beyond the video. Every output and SQL line below is from a real run.

---

## 1. Why Spring Data JPA

Each layer removes more of the code you write:

| Level | You write | Example |
|---|---|---|
| Plain JDBC ([07_jdbc.md](07_jdbc.md)) | Connection, SQL, `ResultSet` loop, close, `SQLException` | `ps.setInt(1, …); rs.getInt("rollno")` |
| Spring JDBC ([14_spring_jdbc.md](14_spring_jdbc.md)) | SQL + `RowMapper` | `jdbc.query("select * from student", mapper)` |
| Hibernate / JPA ([10_orm.md](10_orm.md), [11_hibernate.md](11_hibernate.md)) | Entity annotations + session/`EntityManager` code, a DAO class per entity | `em.persist(s); em.find(Student.class, 101)` |
| **Spring Data JPA** | Entity + **an interface**, nothing else | `repo.save(s); repo.findById(101); repo.findByMarksGreaterThan(72)` |

With Hibernate alone, every project repeated the same DAO code for every entity: open a session, begin a transaction, `persist`/`find`/`merge`/`remove`, commit, close. **Spring Data JPA** (a Spring Data project, since 2011) writes that class for you:

- You declare `interface StudentRepo extends JpaRepository<Student, Integer> {}`.
- At startup Spring generates an implementation (a proxy) with `save`, `findAll`, `findById`, `count`, `deleteById`, … ready to use.
- You add methods like `findByMarksGreaterThan(int marks)`, and Spring **builds the query from the method name**.

It still uses Hibernate underneath: your SQL appears in the log as `Hibernate: select …`.

---

## 2. The layers

```
Your code:     StudentRepo  (interface you write)          ← Spring Data JPA (spring-data-jpa)
                    │  generated proxy → SimpleJpaRepository
                    ▼
Standard API:  jakarta.persistence.EntityManager            ← JPA = Jakarta Persistence (a specification)
                    │
                    ▼
Implementation: Hibernate ORM 6.x                            ← writes the SQL, maps rows ↔ objects
                    │
                    ▼
               JDBC + HikariCP DataSource  →  PostgreSQL / H2 / MySQL …
```

- **JPA** (Java Persistence API, now **Jakarta Persistence**, package `jakarta.persistence` since Spring Boot 3 / Jakarta EE 9; it was `javax.persistence` before) is only a specification: annotations and interfaces.
- **Hibernate** is the implementation Spring Boot uses by default (others: EclipseLink).
- **Spring Data JPA** sits on top and generates repositories.

---

## 3. Creating the project (9.2–9.3, Part18)

**start.spring.io** dependencies:

| Initializr name | Artifact | Brings |
|---|---|---|
| **Spring Data JPA** | `spring-boot-starter-data-jpa` | spring-data-jpa, Hibernate, `spring-boot-starter-jdbc` (HikariCP), transactions |
| **PostgreSQL Driver** (course 9.x) | `org.postgresql:postgresql` (`runtime`) | Driver |
| **H2 Database** (spring6yt Part18) | `com.h2database:h2` (`runtime`) | In-memory DB |
| Spring Web, Lombok, DevTools (Part18, Job app) | as before | REST API |

```xml
<dependency>
    <groupId>org.springframework.boot</groupId>
    <artifactId>spring-boot-starter-data-jpa</artifactId>
</dependency>
<dependency>
    <groupId>org.postgresql</groupId>
    <artifactId>postgresql</artifactId>
    <scope>runtime</scope>
</dependency>
```

The data-jpa starter already includes the JDBC starter, so `JdbcTemplate` from the last part is still available in the same app.

---

## 4. `application.properties`

The lecturer's course steps (PostgreSQL):

```properties
spring.datasource.url=jdbc:postgresql://localhost:5432/telusko
spring.datasource.username=postgres
spring.datasource.password=Lumia@540
spring.datasource.driver-class-name=org.postgresql.Driver
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=true
```

spring6yt Part19 (H2):

```properties
spring.application.name=Part13-simpleWebApp
spring.datasource.url=jdbc:h2:mem:telusko
spring.jpa.show-sql=true
spring.datasource.username=navin
spring.datasource.password=telusko
```

(For an in-memory H2 database, any username/password creates that user on first connect.)

**`spring.jpa.hibernate.ddl-auto`**: what Hibernate does to the tables at startup (Hibernate's `hibernate.hbm2ddl.auto`, seen in [11_hibernate.md](11_hibernate.md)):

| Value | Startup | Shutdown | Use |
|---|---|---|---|
| `none` | nothing | nothing | Production (tables made by Flyway/Liquibase/DBA) |
| `validate` | checks tables match entities, fails if not | nothing | Production safety check |
| `update` | creates missing tables/columns, **never drops** | nothing | Learning, dev (the lecturer's choice) |
| `create` | drops and recreates tables | nothing | Tests |
| `create-drop` | drops and recreates | drops | Tests, demos |

**Spring Boot's default**: `create-drop` for an **embedded** DB (H2) when no Flyway/Liquibase is present, otherwise `none`. That's why Part19 (no `ddl-auto` set) logged:

```
Hibernate: drop table if exists product cascade
Hibernate: create table product (price integer not null, prod_id integer not null, prod_name varchar(255), primary key (prod_id))
```

and the PostgreSQL steps needed `ddl-auto=update` (default there would be `none` → "relation does not exist").

Other useful properties:

```properties
spring.jpa.show-sql=true                          # print SQL (to stdout, as "Hibernate: ...")
spring.jpa.properties.hibernate.format_sql=true   # multi-line SQL
logging.level.org.hibernate.orm.jdbc.bind=trace   # show the values bound to ? (Hibernate 6)
spring.jpa.open-in-view=false                     # silence the warning below; see section 19
```

Every web app with JPA logs this warning at startup (seen in the Job app):

```
WARN ... spring.jpa.open-in-view is enabled by default. Therefore, database queries may be performed during view rendering. Explicitly configure spring.jpa.open-in-view to disable this warning
```

---

## 5. The entity (9.3)

```java
@Component
@Scope("prototype")
@Entity
public class Student {

	//properties
	@Id
	private int rollNo;
	private String name;
	private int marks;

	//getters and setters
	...
	@Override
	public String toString() {
		return "Student [rollNo=" + rollNo + ", name=" + name + ", marks=" + marks + "]";
	}
}
```

- `@Entity` (`jakarta.persistence`): this class maps to a table. It needs a no-arg constructor (the implicit default one here).
- `@Id`: the primary key. Every entity must have one.
- `@Component @Scope("prototype")` are only there because the lecturer gets students with `context.getBean(Student.class)` (same as the JDBC part). They have **nothing to do with JPA**; normally you write `new Student()`.

Hibernate generated this table on the first run (9.3):

```
Hibernate: create table student (roll_no integer not null, marks integer not null, name varchar(255), primary key (roll_no))
```

- **Naming:** Spring Boot's naming strategy turns camelCase into snake_case: `rollNo` → `roll_no`, `postTechStack` → `post_tech_stack`, class `JobPost` → table `job_post`.
- `int` fields become `not null` (a primitive can't be null); `String` → `varchar(255)`.

Customizing (from the demo):

```java
@Entity
@Table(name = "courses")
public class Course {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)        // database generates the id
    private Integer id;

    @Column(name = "course_title", nullable = false, length = 60)
    private String title;
    ...
}
```

```
Hibernate: create table courses (id integer generated by default as identity, course_title varchar(60) not null, primary key (id))
>> generated id: Course 1 Spring Data JPA
>> generated id 2: Course 2 Hibernate
```

| Annotation | Purpose |
|---|---|
| `@Entity` | Class ↔ table |
| `@Table(name=…)` | Table name |
| `@Id` | Primary key |
| `@GeneratedValue(strategy=IDENTITY / SEQUENCE / AUTO / UUID)` | Let the DB/Hibernate create the id |
| `@Column(name, nullable, length, unique)` | Column details (also used for DDL) |
| `@Transient` | Field not stored |
| `@Enumerated(EnumType.STRING)` | Store enum by name |
| `@OneToMany`, `@ManyToOne`, … | Relationships (see [11_hibernate.md](11_hibernate.md)) |

---

## 6. The repository: an interface, no code (9.3)

```java
@Repository
public interface StudentRepo extends JpaRepository<Student, Integer> {

}
```

- `JpaRepository<T, ID>`: `T` = entity type, `ID` = type of its `@Id` (`Integer` for `int rollNo`).
- No class implements it. At startup Spring Data creates a **proxy**. From the demo:

```
>> repo class: jdk.proxy2.$Proxy96
>> repo interfaces: [interface demo.StudentRepo, interface org.springframework.data.repository.Repository,
                     interface org.springframework.transaction.interceptor.TransactionalProxy, ...]
```

  The proxy forwards the standard methods to `SimpleJpaRepository` (which uses the `EntityManager`) and builds queries for your own methods. It is **transactional**: each method runs in a transaction.

- `@Repository` is optional on these interfaces (Spring Data finds every interface extending `Repository` under the main class's package). The demo's repos have no annotation and work.

**Interface hierarchy** (Spring Data 3.x):

```
Repository<T, ID>                              marker
├── CrudRepository<T, ID>                      save, saveAll, findById, existsById, findAll (Iterable), count, deleteById, delete, deleteAll
│   └── ListCrudRepository<T, ID>              same, but returns List      (Spring Data 3.0)
├── PagingAndSortingRepository<T, ID>          findAll(Sort), findAll(Pageable)
│   └── ListPagingAndSortingRepository<T, ID>  (Spring Data 3.0)
└── JpaRepository<T, ID>                       extends both List* + QueryByExampleExecutor:
                                               flush, saveAndFlush, saveAllAndFlush, deleteAllInBatch, getReferenceById ...
```

`JpaRepository` is the usual choice: it has everything.

Using it (the lecturer's `main`):

```java
ApplicationContext context = SpringApplication.run(SpringDataJpaExApplication.class, args);
Student s1 = context.getBean(Student.class);
Student s2 = context.getBean(Student.class);
Student s3 = context.getBean(Student.class);

StudentRepo repo = context.getBean(StudentRepo.class);
```

In a service you inject it like any bean (`@Autowired StudentRepo repo;` or a constructor).

---

## 7. `save`: insert (9.3)

```java
s1.setRollNo(101); s1.setName("Navin"); s1.setMarks(75);
s2.setRollNo(102); s2.setName("Kiran"); s2.setMarks(80);
s3.setRollNo(103); s3.setName("Harsh"); s3.setMarks(70);

repo.save(s1);
repo.save(s2);
repo.save(s3);
```

Real log (first run on an empty PostgreSQL database):

```
Hibernate: create table student (roll_no integer not null, marks integer not null, name varchar(255), primary key (roll_no))
Hibernate: select s1_0.roll_no,s1_0.marks,s1_0.name from student s1_0 where s1_0.roll_no=?
Hibernate: insert into student (marks,name,roll_no) values (?,?,?)
Hibernate: select s1_0.roll_no,s1_0.marks,s1_0.name from student s1_0 where s1_0.roll_no=?
Hibernate: insert into student (marks,name,roll_no) values (?,?,?)
Hibernate: select s1_0.roll_no,s1_0.marks,s1_0.name from student s1_0 where s1_0.roll_no=?
Hibernate: insert into student (marks,name,roll_no) values (?,?,?)
```

**Why a SELECT before each INSERT?** `save()` asks "is this entity new?":

```java
// SimpleJpaRepository.save (simplified)
if (entityInformation.isNew(entity)) { em.persist(entity); return entity; }   // INSERT directly
else                                 { return em.merge(entity); }              // SELECT, then INSERT or UPDATE
```

- "New" means the id is `null` (wrapper/object id) or `0` (primitive id), or `@Version` is null.
- `rollNo = 101` is set by hand, so Spring treats it as **not new** → `merge` → Hibernate SELECTs the row; none found → INSERT. Found → UPDATE (section 13).
- With `@GeneratedValue Integer id` (still `null` before saving) it's new → plain INSERT with no SELECT, and the returned object carries the generated id.

`save` **returns** the saved entity: use the returned object (`Student saved = repo.save(s);`), it's the one with the generated id / managed state.

`saveAll(list)` saves many (used by the Job app's `load`).

---

## 8. `findAll` (9.4)

```java
System.out.println(repo.findAll());
```

```
Hibernate: select s1_0.roll_no,s1_0.marks,s1_0.name from student s1_0
[Student [rollNo=101, name=Navin, marks=75], Student [rollNo=102, name=Kiran, marks=80], Student [rollNo=103, name=Harsh, marks=70]]
```

The rows survived from 9.3 because the data is in PostgreSQL and `ddl-auto=update` never drops tables. (The saves are commented out in 9.4. Running 9.3 again would not fail with a duplicate key either: `save` SELECTs first, finds the row, and merges into it instead of inserting.)

No `RowMapper`: Hibernate maps columns to fields itself.

---

## 9. `findById` and `Optional` (9.5)

```java
Optional<Student> s = repo.findById(103);
System.out.println(s.orElse(new Student()));
```

```
Hibernate: select s1_0.roll_no,s1_0.marks,s1_0.name from student s1_0 where s1_0.roll_no=?
Student [rollNo=103, name=Harsh, marks=70]
```

`findById` returns **`java.util.Optional<T>`** (Java 8), because the row may not exist. From the demo: `findById(999)` → `Optional.empty`.

| Way to unwrap | Missing row gives |
|---|---|
| `s.orElse(new Student())` (lecturer) | an empty `Student [rollNo=0, name=null, marks=0]` |
| `s.orElse(null)` | `null` |
| `s.orElseThrow()` | `NoSuchElementException` |
| `s.orElseThrow(() -> new StudentNotFound(id))` | your exception (map it to 404 in REST) |
| `s.isPresent()` / `s.ifPresent(x -> …)` | test / act only if present |
| `s.map(Student::getName).orElse("unknown")` | transform |

Returning an empty object (lecturer's style) is what made `GET /products/999` answer `200 {"prodId":0,"prodName":null,"price":0}` (section 18). A real API should return 404.

Related: `existsById(id)` → boolean, `getReferenceById(id)` → a lazy proxy without querying (fails later if missing).

---

## 10. Query methods: queries from method names (9.6)

The lecturer's 9.6 repository:

```java
public interface StudentRepo extends JpaRepository<Student, Integer> {

//	@Query("select s from Student s where s.name=?1")
//	List<Student> findByName(String name);
//	List<Student> findByMarks(int marks);
	List<Student> findByMarksGreaterThan(int marks);
}
```

```java
System.out.println(repo.findByMarksGreaterThan(72));
```

```
Hibernate: select s1_0.roll_no,s1_0.marks,s1_0.name from student s1_0 where s1_0.marks>?
[Student [rollNo=101, name=Navin, marks=75], Student [rollNo=102, name=Kiran, marks=80]]
```

There's no implementation and no SQL: Spring Data **parses the method name** at startup. ("Query DSL" in the folder name means this naming language; it isn't the separate Querydsl library.)

How a name is read:

```
find  By  Marks  GreaterThan
 │     │    │        └─ operator (keyword)
 │     │    └─ entity FIELD name (not the column name): Student.marks
 │     └─ start of the criteria
 └─ subject: find / read / get / query / search / stream / count / exists / delete / remove
```

Demo data: 101 Navin 75, 102 Kiran 80, 103 Harsh 70, 104 Sushil 92, 105 Navya 64. Real results and the SQL Hibernate generated:

| Method | Result / SQL |
|---|---|
| `findByName("Navin")` | `[101 Navin 75]` |
| `findByMarks(80)` | `[102 Kiran 80]` |
| `findByMarksGreaterThan(72)` | `[101 Navin 75, 102 Kiran 80, 104 Sushil 92]` |
| `findByNameStartingWithAndMarksGreaterThan("Nav", 70)` | `[101 Navin 75]` (Navya has 64) |
| `findByNameContainingIgnoreCase("IR")` | `[102 Kiran 80]` · `where upper(s1_0.name) like upper(?) escape '\'` |
| `findByMarksBetweenOrderByMarksDesc(65, 85)` | `[102 Kiran 80, 101 Navin 75, 103 Harsh 70]` · `where marks between ? and ? order by marks desc` |
| `findTop2ByOrderByMarksDesc()` | `[104 Sushil 92, 102 Kiran 80]` · `order by marks desc fetch first ? rows only` |
| `Optional<Student> findFirstByName("Ghost")` | `Optional.empty` · `fetch first ? rows only` |
| `long countByMarksGreaterThan(70)` | `3` · `select count(s1_0.roll_no) … where marks>?` |
| `boolean existsByName("Harsh")` | `true` · `select s1_0.roll_no … where name=? fetch first ? rows only` |

Keywords (most used):

| Keyword | Example | JPQL meaning |
|---|---|---|
| `And`, `Or` | `findByNameAndMarks` | `name = ?1 and marks = ?2` |
| `Is`, `Equals` (or nothing) | `findByName`, `findByNameIs` | `= ?` |
| `Not` | `findByNameNot` | `<> ?` |
| `LessThan`, `LessThanEqual`, `GreaterThan`, `GreaterThanEqual` | `findByMarksLessThan` | `<`, `<=`, `>`, `>=` |
| `Between` | `findByMarksBetween(lo, hi)` | `between ?1 and ?2` |
| `After`, `Before` | `findByJoinDateAfter` | dates |
| `IsNull`, `IsNotNull` | `findByNameIsNull` | `is null` |
| `Like`, `NotLike` | `findByNameLike("Na%")` | you supply `%` |
| `StartingWith`, `EndingWith`, `Containing` | `findByNameContaining("ir")` | `like 'x%'`, `'%x'`, `'%x%'` (added for you) |
| `In`, `NotIn` | `findByRollNoIn(List.of(101,103))` | `in (...)` |
| `True`, `False` | `findByActiveTrue()` | `= true` |
| `IgnoreCase`, `AllIgnoreCase` | `findByNameIgnoreCase` | `upper(name) = upper(?)` |
| `OrderBy…Asc/Desc` | `findByMarksGreaterThanOrderByNameAsc` | `order by` |
| `Top`/`First` + number | `findTop3By…`, `findFirstBy…` | limit |
| `Distinct` | `findDistinctByName` | `select distinct` |
| Nested property | `findByAddressCity` | `address.city` |

Return types: `List<T>`, `T` (null if none, exception if >1), `Optional<T>`, `Stream<T>`, `Page<T>`, `Slice<T>`, `long` (count), `boolean` (exists), projections (section 16).

**A wrong field name fails at startup**, not when called. Adding `List<Student> findByAge(int age);` (Student has no `age`):

```
Caused by: org.springframework.data.repository.query.QueryCreationException: Could not create query for public abstract java.util.List demo.StudentRepo.findByAge(int)
Caused by: org.springframework.data.mapping.PropertyReferenceException: No property 'age' found for type 'Student'; Did you mean 'name'
```

Good: typos are caught as soon as the app starts. Use **field** names (`rollNo`), not column names (`roll_no`): `findByRoll_no` would fail.

When a name grows past 3 conditions it becomes unreadable: switch to `@Query`.

---

## 11. `@Query`: write JPQL or SQL yourself (9.6)

The lecturer's commented line:

```java
@Query("select s from Student s where s.name=?1")
List<Student> findByName(String name);
```

**JPQL** (Jakarta Persistence Query Language, like HQL in [11_hibernate.md](11_hibernate.md)) uses **class and field names**: `Student`, `s.name`, not table/column names. `?1` = first method parameter.

From the demo:

```java
@Query("select s from Student s where s.name = ?1")
List<Student> jpqlByName(String name);                         // [102 Kiran 80]  for "Kiran"

@Query("select s from Student s where s.marks >= :min order by s.name")
List<Student> jpqlMin(@Param("min") int min);                  // named parameter
                                                               // [102 Kiran 80, 101 Navin 75, 104 Sushil 92] for 75

@Query(value = "select * from student where marks > ? order by marks", nativeQuery = true)
List<Student> nativeAbove(int marks);                          // real SQL, table/column names
                                                               // [102 Kiran 80, 104 Sushil 92] for 75

@Query("select avg(s.marks) from Student s")
Double avgMarks();                                              // 76.2
                                                               // SQL: select avg(cast(s1_0.marks as float(53))) from student s1_0
```

| | Query method | `@Query` JPQL | `@Query(nativeQuery = true)` |
|---|---|---|---|
| Written in | method name | JPQL (entities/fields) | SQL (tables/columns) |
| Checked | at startup | at startup | only when run |
| Database-independent | yes | yes | no |
| Use for | simple filters | joins, aggregates, readable complex queries | DB-specific features, tuning |

(`@Param` isn't needed if the code is compiled with `-parameters`, which Spring Boot's Maven parent turns on; it's still common for clarity.)

---

## 12. Update and delete (9.7)

The lecturer's 9.7: `s2` gets rollNo 102 with **new marks 65**. First he saves it (that line is commented out in the final commit), then deletes it:

```java
s2.setRollNo(102);
s2.setName("Kiran");
s2.setMarks(65);

System.out.println(repo.save(s2));    // update
repo.delete(s2);                       // delete (as committed)
```

Run 1 (`save`):

```
Hibernate: select s1_0.roll_no,s1_0.marks,s1_0.name from student s1_0 where s1_0.roll_no=?
Hibernate: update student set marks=?,name=? where roll_no=?
Student [rollNo=102, name=Kiran, marks=65]
```

Run 2 (`delete`):

```
Hibernate: select s1_0.roll_no,s1_0.marks,s1_0.name from student s1_0 where s1_0.roll_no=?
Hibernate: delete from student where roll_no=?
```

Table afterwards:

```
 roll_no | marks | name
---------+-------+-------
     101 |    75 | Navin
     103 |    70 | Harsh
```

- **There is no `update()` method:** `save()` does both. Row exists → UPDATE; doesn't → INSERT (an "upsert"). The SELECT decides.
- `save` updates **all** columns from the object: a field you left `null`/0 overwrites the stored value. To change one field, load → modify → save (or section 15's dirty checking).
- `delete(entity)` and `deleteById(id)` also load first, then delete.
- **Missing rows are ignored silently** (Spring Data 3.x; in 2.x `deleteById` threw `EmptyResultDataAccessException`). Demo: `deleteById(999)` → no exception; `delete(new Student(998, …))` → no exception. Check `existsById` first if you must report "not found".

| Method | Does |
|---|---|
| `delete(entity)` | delete one |
| `deleteById(id)` | delete one by id |
| `deleteAll(iterable)` / `deleteAllById(ids)` | one DELETE per entity |
| `deleteAll()` | loads all, deletes one by one |
| `deleteAllInBatch()` | single `delete from student` (no loading) |
| `deleteByName(…)` (query method) | derived delete; needs `@Transactional` |

---

## 13. `@Modifying`: bulk UPDATE/DELETE queries

`save` updates one entity. To update many rows in one statement, write the query and mark it `@Modifying`:

```java
@Modifying
@Query("update Student s set s.marks = s.marks + :bonus where s.marks < :limit")
int addBonusNoTx(@Param("bonus") int bonus, @Param("limit") int limit);

@Transactional
@Modifying
@Query("update Student s set s.marks = s.marks + :bonus where s.marks < :limit")
int addBonus(@Param("bonus") int bonus, @Param("limit") int limit);
```

Demo:

```
>> @Modifying without @Transactional: org.springframework.dao.InvalidDataAccessApiUsageException: Executing an update/delete query
>> @Modifying with @Transactional rows: 1
Hibernate: update student set marks=(marks+cast(? as integer)) where marks<?
>> after bonus: [101 Navin 75, 102 Kiran 80, 103 Harsh 70, 104 Sushil 92, 105 Navya 69]
```

- Without `@Modifying`, Spring assumes a SELECT and fails.
- An UPDATE/DELETE query needs a **read-write transaction**. The built-in write methods (`save`, `delete`…) bring their own; a query method you declare does not, so put `@Transactional` on it or call it from a `@Transactional` service method.
- Returns the number of rows changed (`int`/`void`).
- A bulk query bypasses the persistence context: entities already loaded keep old values. `@Modifying(clearAutomatically = true)` clears them.

---

## 14. Sorting and paging

`JpaRepository` already has `findAll(Sort)` and `findAll(Pageable)`:

```java
repo.findAll(Sort.by("name"));
// [103 Harsh 70, 102 Kiran 80, 101 Navin 75, 105 Navya 64, 104 Sushil 92]

Page<Student> page = repo.findAll(PageRequest.of(1, 2, Sort.by("marks").descending()));
// page.getContent()       = [101 Navin 75, 103 Harsh 70]
// page.getTotalElements() = 5, getTotalPages() = 3, hasNext() = true
```

SQL for the page (plus a `select count(*)` to get the total):

```
select ... from student s1_0 order by s1_0.marks desc offset ? rows fetch first ? rows only
select count(*) from student s1_0
```

- Page numbers start at **0**: `PageRequest.of(1, 2)` is the second page of size 2 (rows 3–4 in marks order 92, 80, **75, 70**, 64).
- Query methods can take them too: `Page<Student> findByMarksGreaterThan(int m, Pageable p)`, `List<Student> findByName(String n, Sort s)`.
- `Slice<T>` = like `Page` but without the count query (just "is there a next one?").
- In a REST controller, Spring can build the `Pageable` from `?page=0&size=10&sort=marks,desc`.

---

## 15. Transactions and dirty checking

Inside a transaction, entities you load are **managed** (in the persistence context, Hibernate's first-level cache from [11_hibernate.md](11_hibernate.md)). Hibernate remembers their original state and, at commit, writes any changes: **no `save()` needed**.

```java
@Service
public class Tx {
    private final StudentRepo repo;
    public Tx(StudentRepo repo) { this.repo = repo; }

    @Transactional
    public void dirtyCheck() {
        Student s = repo.findById(103).orElseThrow();
        s.setMarks(77);                       // no save() call
    }

    public void noTx() {
        Student s = repo.findById(105).orElseThrow();
        s.setMarks(99);                       // no save() and no transaction
    }
}
```

Demo:

```
>> 103 after dirty check: 103 Harsh 77         ← UPDATE ran at commit
>> 105 after noTx change: 105 Navya 69         ← nothing saved: the entity was detached after findById's own transaction
Hibernate: update student set marks=?,name=? where roll_no=?
```

Rules (same as JDBC's `@Transactional` in [14_spring_jdbc.md](14_spring_jdbc.md), section 18):

- Put `@Transactional` on **service** methods that do several repository calls, so they commit or roll back together.
- Rollback on `RuntimeException` (all `DataAccessException`s are runtime).
- It works through a proxy: calling it from inside the same class skips it.
- `@Transactional(readOnly = true)` for read-only service methods.

---

## 16. Projections: fetch only some columns

An interface with getters for the fields you want:

```java
public interface NameView { String getName(); int getMarks(); }

List<NameView> findByMarksLessThan(int marks);       // in StudentRepo
```

```
>> projection: Harsh 70 ($Proxy102)
>> projection: Navya 64 ($Proxy102)
```

Spring fills a generated proxy of the interface. Records/DTO classes also work (`record NameDto(String name, int marks)`) as a return type. Useful for API responses that shouldn't expose the whole entity.

---

## 17. `data.sql` with JPA: the ordering trap

With JPA, Spring Boot runs `data.sql` **before** Hibernate creates the tables. A demo with `data.sql` inserting students, on H2 (`create-drop`):

```
Caused by: org.springframework.jdbc.datasource.init.ScriptStatementFailedException: Failed to execute SQL script statement #1 of URL [... data.sql]: insert into stud...
Caused by: org.h2.jdbc.JdbcSQLSyntaxErrorException: Table "STUDENT" not found (this database is empty); SQL statement:
```

Fix:

```properties
spring.jpa.defer-datasource-initialization=true    # run data.sql AFTER Hibernate builds the schema
```

With that the demo started and `count` was 5. For non-embedded databases (PostgreSQL) you also need `spring.sql.init.mode=always` (see [14_spring_jdbc.md](14_spring_jdbc.md), section 7), and the inserts must be repeatable because `update` keeps the data.

Use column names in `data.sql` (`roll_no`), since it's plain SQL.

The Job app takes another route: a `/load` endpoint that calls `repo.saveAll(...)` (section 19).

---

## 18. spring6yt Part18/19: the Product REST API on JPA + H2

**Part18** adds the dependencies (`spring-boot-starter-data-jpa`, `h2`) and the H2 URL; the service still uses the `ArrayList`.

**Part19** switches to JPA. The diff:

```diff
-@Component
+@Entity
 public class Product {
+    @Id
     private int prodId;
     private String prodName;
     private int price;
 }
```

```java
@Repository
public interface ProductRepo extends JpaRepository<Product, Integer> {
}
```

```java
@Service
public class ProductService {

    @Autowired
    ProductRepo repo;

    public List<Product> getProducts()            { return repo.findAll(); }
    public Product getProductById(int prodId)     { return repo.findById(prodId).orElse(new Product()); }
    public void addProduct(Product prod)          { repo.save(prod); }
    public void updateProduct(Product prod)       { repo.save(prod); }
    public void deleteProduct(int prodId)         { repo.deleteById(prodId); }
}
```

All the hand-written list code (index-searching loops for update and delete) disappears. The controller is unchanged from [13_spring_boot_rest_api.md](13_spring_boot_rest_api.md).

Tested with curl (port changed to 8096):

| Request | Response | SQL |
|---|---|---|
| `GET /products` (fresh start) | `[]` (in-memory DB, `create-drop`) | select |
| `POST /products` 101 Iphone 50000, 102 Canon Camera 70000 | `200` | select + insert each |
| `GET /products` | `[{"prodId":101,"prodName":"Iphone","price":50000},{"prodId":102,...}]` | select |
| `GET /products/102` | `{"prodId":102,"prodName":"Canon Camera","price":70000}` | select where |
| `GET /products/999` | `200 {"prodId":0,"prodName":null,"price":0}` | select where |
| `PUT /products` 102 price 65000 | `200` | select + **update** |
| `PUT /products` with **new** id 555 | `200`, and product 555 now **exists** | select + **insert** |
| `DELETE /products/101` | `200` | select + delete |
| `DELETE /products/999` | `200` (nothing deleted, no error) | select only |

Lessons: `save` makes PUT an upsert, missing ids give 200, and GET of a missing id returns a fake empty product. The fix pattern (from [13_spring_boot_rest_api.md](13_spring_boot_rest_api.md)): return `ResponseEntity`, check `existsById`/`Optional`, and answer 404 (the lecturer does this later in the Project part).

**H2 console:** devtools turns `spring.h2.console.enabled` on by default, so with Part19's devtools you can open `http://localhost:8080/h2-console` with JDBC URL `jdbc:h2:mem:telusko`, user `navin`, password `telusko`. Without devtools, set `spring.h2.console.enabled=true`.

---

## 19. The Job app on JPA (course 9.8–9.10)

**9.8** adds the dependencies and `JobRepo`, **9.9** turns `JobPost` into an entity and adds a `/load` endpoint, **9.10** adds keyword search.

```java
@Data
@NoArgsConstructor
@AllArgsConstructor
@Entity
public class JobPost {
	@Id
	private int postId;
	private String postProfile;
	private String postDesc;
	private Integer reqExperience;
	private List<String> postTechStack;
}
```

```java
@Repository
public interface JobRepo extends JpaRepository<JobPost, Integer> {

	List<JobPost> findByPostProfileContainingOrPostDescContaining(String postProfile, String postDesc);
}
```

Service (all list code replaced by repository calls, as in Part19), plus:

```java
public void load() {
	List<JobPost> jobs = new ArrayList<>(List.of(
		new JobPost(1, "Software Engineer", "Exciting opportunity for a skilled software engineer.", 3, List.of("Java", "Spring", "SQL","API")),
		new JobPost(2, "Data Scientist", "Join our data science team and work on cutting-edge projects.", 5, List.of("Python", "Machine Learning", "TensorFlow","API")),
		new JobPost(3, "Frontend Developer", "Create API amazing user interfaces with our talented frontend team.", 2, List.of("JavaScript", "React", "CSS","API")),
		new JobPost(4, "Network Engineer", "Design and API maintain our robust network infrastructure.", 4, List.of("Cisco", "Routing", "Firewalls")),
		new JobPost(5, "UX Designer", "Shape the user experience with your creative design skills.", 3, List.of("UI/UX Design", "Adobe XD", "Prototyping"))
	));
	repo.saveAll(jobs);
}

public List<JobPost> search(String keyword) {
	return repo.findByPostProfileContainingOrPostDescContaining(keyword, keyword);
}
```

Controller additions:

```java
@GetMapping("jobPosts/keyword/{keyword}")
public List<JobPost> searchByKeyword(@PathVariable("keyword") String keyword) {
	return service.search(keyword);
}

@GetMapping("load")
public String loadData() {
	service.load();
	return "success";
}
```

**The `List<String>` field.** Hibernate 6 maps a basic `List<String>` to an **array column** on PostgreSQL:

```
Hibernate: create table job_post (post_id integer not null, post_desc varchar(255), post_profile varchar(255), post_tech_stack varchar(255) array, req_experience integer, primary key (post_id))
```

```
 post_id |    post_profile    |              post_tech_stack
---------+--------------------+--------------------------------------------
       1 | Software Engineer  | {Java,Spring,SQL,API}
       2 | Data Scientist     | {Python,"Machine Learning",TensorFlow,API}
       ...
```

(Hibernate 5 couldn't map this without `@ElementCollection`, which stores the list in a separate `job_post_post_tech_stack` table. `@ElementCollection` is the portable choice.)

Tested on PostgreSQL (port 8097):

| Request | Result |
|---|---|
| `GET /jobPosts` (fresh DB) | `[]` |
| `GET /load` | `success` (5 inserts) |
| `GET /jobPost/2` | the Data Scientist post, `postTechStack` as a JSON array |
| `GET /jobPosts/keyword/API` | posts **3 and 4** only |
| `GET /jobPosts/keyword/api` | `[]` |
| `GET /jobPosts/keyword/Engineer` | Software Engineer, Network Engineer |
| `GET /load` again | `success`, still 5 rows (`saveAll` = merge, updates in place) |

Generated SQL:

```
select ... from job_post jp1_0 where jp1_0.post_profile like ? escape '\' or jp1_0.post_desc like ? escape '\'
```

Two things the search doesn't do:

1. **Case-sensitive**: PostgreSQL `like` is case-sensitive, so "api" finds nothing. Fix: `findByPostProfileContainingIgnoreCaseOrPostDescContainingIgnoreCase` (the demo showed `IgnoreCase` → `upper(...) like upper(?)`).
2. **Doesn't search `postTechStack`**: posts 1 and 2 list "API" only in the tech stack, so they're missing. You'd need a custom `@Query` (e.g. native `where ? = any(post_tech_stack)` on PostgreSQL).

---

## 20. Comparison: Spring JDBC vs Spring Data JPA

| | Spring JDBC (`JdbcTemplate`) | Spring Data JPA |
|---|---|---|
| You write | SQL + `RowMapper` | entity + repository interface |
| Table creation | `schema.sql` | `ddl-auto` (dev) / Flyway (prod) |
| CRUD | one SQL per method | inherited (`save`, `findById`, …) |
| Custom queries | SQL | method names, JPQL `@Query`, native SQL |
| Update | `update student set …` | `save(entity)` (select + update) or dirty checking |
| Paging | write `limit/offset` | `Pageable` |
| SQL control | full | generated (watch N+1, extra SELECTs) |
| Relationships | manual joins | `@OneToMany`, lazy loading |
| Startup cost | small | larger (Hibernate boot) |

---

## 21. Running

The course projects (Maven wrapper included):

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

Override properties at start, e.g. another port or the data-init flag:

```bash
./mvnw spring-boot:run -Dspring-boot.run.arguments="--server.port=8081 --spring.jpa.defer-datasource-initialization=true"
```
```bat
mvnw spring-boot:run -Dspring-boot.run.arguments="--server.port=8081 --spring.jpa.defer-datasource-initialization=true"
```
```powershell
.\mvnw spring-boot:run "-Dspring-boot.run.arguments=--server.port=8081 --spring.jpa.defer-datasource-initialization=true"
```

Or a built jar: `java -jar target/app.jar --server.port=8081`.

Test the Job app search (all three shells; in Windows PowerShell 5.1 use `curl.exe`, since `curl` is an alias for `Invoke-WebRequest`):

```bash
curl http://localhost:8080/load
curl http://localhost:8080/jobPosts/keyword/API
```
```powershell
curl.exe http://localhost:8080/load
curl.exe http://localhost:8080/jobPosts/keyword/API
```

> **Lombok on new JDKs:** with JDK 23+ annotation processing is off by default. On a Boot **3.2.x** project, `-Dmaven.compiler.proc=full` alone wasn't enough here (the Boot 3.2 parent's older compiler plugin ignored it, giving `constructor JobPost in class JobPost cannot be applied to given types`). It built with `-Dlombok.version=1.18.48 -Dmaven-compiler-plugin.version=3.13.0 -Dmaven.compiler.proc=full`. On JDK 21 (the project's `java.version`) none of this is needed.

---

## 22. Common errors

| Error | Cause | Fix |
|---|---|---|
| `Not a managed type: class ...Student` | Missing `@Entity`, or entity outside the main class's package | Add `@Entity`; keep packages under the main class |
| `No identifier specified for entity` | No `@Id` | Add `@Id` |
| `relation "student" does not exist` | `ddl-auto` is `none` (default for PostgreSQL) and no table | `ddl-auto=update` (dev) or create the table / Flyway |
| `Table "STUDENT" not found` from `data.sql` | `data.sql` ran before Hibernate made tables | `spring.jpa.defer-datasource-initialization=true` |
| `PropertyReferenceException: No property 'age' found for type 'Student'` | Query method uses a field that doesn't exist (or a column name) | Use the entity's field names |
| `InvalidDataAccessApiUsageException: Executing an update/delete query` | `@Modifying` query without a transaction | Add `@Transactional` |
| `DataIntegrityViolationException` | `null` in a `nullable=false` column, value too long for `varchar(255)`, duplicate key (both seen in the demo) | Validate input, fix lengths |
| Data gone after restart | H2 in-memory + `create-drop` | File URL `jdbc:h2:file:./data/db`, or `ddl-auto=update` with a real DB |
| Changes to an entity not saved | Changed outside a transaction (detached), no `save` | Call `save`, or change it inside a `@Transactional` method |
| `PUT` creates new rows | `save` is insert-or-update | Check `existsById` first, return 404 |
| `LazyInitializationException` | Lazy relationship read after the transaction ended | Fetch join, `@Transactional` service, DTO |
| `Optional` printed as `Optional[...]` | Printed the `Optional` itself | `orElse`, `orElseThrow` |
| Lombok constructors "cannot be applied to given types" | Annotation processing off (JDK 23+) | See section 21 |

---

## Quick Revision

| Topic | Key point |
|---|---|
| Spring Data JPA | Generates repository implementations from interfaces; Hibernate does the SQL underneath |
| Layers | Repository → JPA `EntityManager` (spec) → Hibernate (impl) → JDBC/HikariCP → DB |
| Starter | `spring-boot-starter-data-jpa` + a driver |
| `ddl-auto` | none / validate / update / create / create-drop; Boot default create-drop for H2, none otherwise |
| `show-sql` | Prints `Hibernate: …` SQL |
| `@Entity`, `@Id` | Class ↔ table, primary key; camelCase → snake_case names |
| `@GeneratedValue(IDENTITY)` | DB creates the id; `save` returns it |
| `JpaRepository<T, ID>` | CRUD + List + paging/sorting + flush/batch; implemented by a proxy (`SimpleJpaRepository`) |
| `save` | new → persist (INSERT); id set → merge (SELECT then INSERT/UPDATE): an upsert |
| `findAll`, `findById` | `List<T>`; `Optional<T>` |
| Delete | `delete`, `deleteById`: missing rows ignored silently (Spring Data 3) |
| Query methods | `findBy` + field + keyword (`GreaterThan`, `Containing`, `IgnoreCase`, `OrderBy`, `Top2`…); checked at startup |
| `@Query` | JPQL (entity/field names, `?1`, `:name`) or `nativeQuery = true` (SQL) |
| `@Modifying` | Bulk update/delete query; needs `@Transactional` |
| Paging | `findAll(PageRequest.of(page, size, Sort.by(...)))` → `Page` (0-based) |
| Dirty checking | Managed entity changed inside `@Transactional` → UPDATE at commit, no `save` |
| Projections | Interface with getters as return type → only those columns |
| `data.sql` + JPA | Needs `spring.jpa.defer-datasource-initialization=true` |
| Part19 | Product REST service: list code → `repo.findAll/findById/save/deleteById` |
| Job app | `List<String>` → PostgreSQL array column; `Containing` search is case-sensitive, ignores tech stack |

---

## Check Yourself

1. What does Spring Data JPA add on top of Hibernate/JPA?
<details><summary>Answer</summary>It generates the DAO/repository implementation: you declare an interface extending `JpaRepository<Entity, IdType>` and get `save`, `findAll`, `findById`, `deleteById`, paging, etc., plus queries built from method names. Hibernate still generates and runs the SQL.</details>

2. What are JPA and Hibernate, and how do they relate?
<details><summary>Answer</summary>JPA (Jakarta Persistence, `jakarta.persistence`) is a specification: annotations like `@Entity` and the `EntityManager` API. Hibernate is an implementation of it (Spring Boot's default).</details>

3. Which two annotations does a class need at minimum to be an entity, and what table did `Student` get?
<details><summary>Answer</summary>`@Entity` and `@Id` on the primary key (plus a no-arg constructor). Table `student (roll_no integer not null, marks integer not null, name varchar(255), primary key (roll_no))`: camelCase fields become snake_case columns.</details>

4. Why are `@Component @Scope("prototype")` on the lecturer's `Student`, and are they needed for JPA?
<details><summary>Answer</summary>Only because he gets students with `context.getBean(Student.class)`. JPA doesn't need them; normally you use `new Student()`.</details>

5. List the `ddl-auto` values. Which did the lecturer use, and what's Spring Boot's default for H2 and for PostgreSQL?
<details><summary>Answer</summary>`none`, `validate`, `update`, `create`, `create-drop`. The lecturer used `update`. Boot defaults to `create-drop` for an embedded DB like H2 (with no Flyway/Liquibase), `none` otherwise.</details>

6. `StudentRepo` is an interface with no implementing class. Where does the implementation come from?
<details><summary>Answer</summary>Spring Data creates a JDK dynamic proxy at startup (`jdk.proxy2.$Proxy96` in the demo) that delegates CRUD methods to `SimpleJpaRepository` and builds queries for declared methods. It's transactional.</details>

7. Why did each `repo.save(s)` in 9.3 run a SELECT before the INSERT?
<details><summary>Answer</summary>`save` checks if the entity is new (id null or 0). The roll numbers were set by hand, so it's treated as existing and `em.merge` is used: Hibernate SELECTs the row, finds none, then INSERTs. With a `@GeneratedValue` id that is null, it calls `persist` and just INSERTs.</details>

8. How do you update a row with Spring Data JPA? What did 9.7 log?
<details><summary>Answer</summary>`save` an entity with an existing id: `select ... where roll_no=?` then `update student set marks=?,name=? where roll_no=?`, returning `Student [rollNo=102, name=Kiran, marks=65]`. There's no separate `update` method. Or modify a managed entity inside `@Transactional` (dirty checking).</details>

9. What does `findById` return, and what are three ways to handle a missing row?
<details><summary>Answer</summary>`Optional<T>`. `orElse(default)` (lecturer: `new Student()`), `orElseThrow(...)` (map to 404), `ifPresent`/`isPresent`/`map`. Demo: `findById(999)` → `Optional.empty`.</details>

10. How does Spring Data turn `findByMarksGreaterThan(int marks)` into SQL, and when is a mistake in such a name detected?
<details><summary>Answer</summary>It parses the name: subject `find`, `By`, field `marks`, keyword `GreaterThan` → `where marks > ?`. Errors are found at startup: `findByAge` failed with `PropertyReferenceException: No property 'age' found for type 'Student'`.</details>

11. Write query methods for: names containing a string ignoring case; marks between two values sorted high to low; the top 2 students by marks; count of students above a mark.
<details><summary>Answer</summary>`findByNameContainingIgnoreCase(String s)`, `findByMarksBetweenOrderByMarksDesc(int lo, int hi)`, `findTop2ByOrderByMarksDesc()`, `long countByMarksGreaterThan(int m)`.</details>

12. JPQL vs native query: what's the difference? Rewrite `@Query("select s from Student s where s.name=?1")` as native SQL.
<details><summary>Answer</summary>JPQL uses entity and field names and is DB-independent and checked at startup. Native uses table/column names and real SQL. `@Query(value = "select * from student where name = ?1", nativeQuery = true)`.</details>

13. Why did `addBonusNoTx` fail, and what's needed for a bulk UPDATE query?
<details><summary>Answer</summary>A modifying query needs a read-write transaction: `InvalidDataAccessApiUsageException: Executing an update/delete query`. Use `@Modifying` + `@Query("update ...")` + `@Transactional` (on the method or a calling service). It returns the row count.</details>

14. What happens with `deleteById(999)` when 999 doesn't exist?
<details><summary>Answer</summary>Nothing: Spring Data 3.x silently ignores it (2.x threw `EmptyResultDataAccessException`). In Part19, `DELETE /products/999` returned 200. Use `existsById` first to report 404.</details>

15. In Part19, `PUT /products` with a new id 555 returned 200. What happened in the database, and why?
<details><summary>Answer</summary>Product 555 was inserted: `save` does merge = SELECT then INSERT if missing. The update endpoint behaves like an upsert unless you check existence first.</details>

16. `PageRequest.of(1, 2, Sort.by("marks").descending())` on marks 92, 80, 75, 70, 64: what's in the page, and what extra SQL runs?
<details><summary>Answer</summary>Page index 1 (second page) of size 2: 75 (Navin) and 70 (Harsh). `totalElements=5`, `totalPages=3`. SQL `... order by marks desc offset ? rows fetch first ? rows only` plus a `select count(*)` for the totals.</details>

17. What is dirty checking? Why did 103's change get saved but 105's didn't?
<details><summary>Answer</summary>Hibernate tracks managed entities in a transaction and UPDATEs changed ones at commit. `dirtyCheck()` was `@Transactional`, so changing marks to 77 was written without `save`. `noTx()` had no transaction: the entity from `findById` was detached, so `setMarks(99)` was never written.</details>

18. Why did the demo fail with `Table "STUDENT" not found` from `data.sql`, and how is it fixed?
<details><summary>Answer</summary>With JPA, Boot runs `data.sql` before Hibernate creates tables. Set `spring.jpa.defer-datasource-initialization=true` (and `spring.sql.init.mode=always` for non-embedded DBs).</details>

19. How did Hibernate 6 store `List<String> postTechStack` on PostgreSQL, and what's the portable alternative?
<details><summary>Answer</summary>As an array column `post_tech_stack varchar(255) array` (`{Java,Spring,SQL,API}`). Portable: `@ElementCollection`, which uses a separate table.</details>

20. Why does `/jobPosts/keyword/api` return `[]`, and why does `/keyword/API` miss posts 1 and 2?
<details><summary>Answer</summary>`Containing` → `like`, which is case-sensitive on PostgreSQL; add `IgnoreCase`. The method only searches `postProfile` and `postDesc`; posts 1 and 2 have "API" only in `postTechStack`, which needs a custom query.</details>

21. What is a projection, and what did the demo return for one?
<details><summary>Answer</summary>A return type (interface with getters, or a DTO/record) that holds only some fields, so only those columns are selected. `List<NameView> findByMarksLessThan(72)` returned proxies (`$Proxy102`) with `getName()`/`getMarks()`: Harsh 70, Navya 64.</details>

22. When would you pick `JdbcTemplate` over Spring Data JPA in the same app?
<details><summary>Answer</summary>For complex reports/aggregations, bulk operations, or performance-tuned SQL where you want exact control. Spring Data JPA for regular entity CRUD. Both work together (the JPA starter includes the JDBC starter).</details>
