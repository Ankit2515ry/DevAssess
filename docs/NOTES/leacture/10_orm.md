# What Is an ORM Tool?

- **Video:** [starts at 34:43:17](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=124997s) (a short whiteboard part, about 10 minutes, right before [Hibernate](11_hibernate.md))
- **Lecturer's code:** no separate project for this part. The idea is used straight away in [navinreddy20/hibernateyt](https://github.com/navinreddy20/hibernateyt) (`Alien` class with `aid`, `aname`, `tech`, saved with Hibernate 7 into PostgreSQL).
- **Tested here with:** JDK 25, Hibernate ORM **7.4.18.Final** (implements Jakarta Persistence **3.2.0**), H2 2.5.252 in-memory database. Every SQL statement shown below is copied from the real run.

---

## 1. The problem ORM solves

A Java program thinks in **objects**:

```java
Alien a1 = new Alien(101, "Navin", "Java");
a1.getLaptops().add(new Laptop("Asus", 16));
```

A relational database (PostgreSQL, MySQL, Oracle, H2…) stores **tables, rows and columns**:

```
alien                                   laptop
+-----+------------+------+             +-----+-------+-----+-----------+
| aid | alien_name | tech |             | lid | brand | ram | alien_aid |  ← foreign key
+-----+------------+------+             +-----+-------+-----+-----------+
| 101 | Navin      | Java |             |   1 | Asus  |  16 |       101 |
+-----+------------+------+             +-----+-------+-----+-----------+
```

Something has to **translate between the two worlds** every time you save or load data. In the JDBC part, *you* were that translator. An **ORM tool** does the translation for you.

---

## 2. Recap: the JDBC way (what we hand-write)

`JdbcWay.java` (tested, same `Alien` class as the ORM demo):

```java
try (Connection con = DriverManager.getConnection("jdbc:h2:mem:jdbcdemo", "sa", "")) {

    con.createStatement().execute(
        "create table alien (aid int primary key, alien_name varchar(50) not null, tech varchar(255))");

    Alien a1 = new Alien(101, "Navin", "Java");
    try (PreparedStatement ps = con.prepareStatement("insert into alien values (?, ?, ?)")) {
        ps.setInt(1, a1.getAid());            // object -> columns, one by one
        ps.setString(2, a1.getAname());
        ps.setString(3, a1.getTech());
        ps.executeUpdate();
    }

    List<Alien> aliens = new ArrayList<>();
    try (ResultSet rs = con.createStatement().executeQuery("select aid, alien_name, tech from alien")) {
        while (rs.next())                     // columns -> object, one by one
            aliens.add(new Alien(rs.getInt("aid"), rs.getString("alien_name"), rs.getString("tech")));
    }
    System.out.println("JDBC read: " + aliens);
}
```

Output: `JDBC read: [Alien{aid=101, aname='Navin', tech='Java'}]`

What's painful here:

| JDBC chore | Why it hurts |
|---|---|
| Write every SQL statement as a String | Typos are found only at runtime; SQL is repeated for every class |
| Copy fields into `?` parameters one by one | Add a field to `Alien` → edit every INSERT/UPDATE/SELECT |
| Copy columns from `ResultSet` into objects one by one | Same; 20 columns = 20 lines per query |
| Write `CREATE TABLE` yourself | Keep Java class and table in sync by hand |
| Relationships: load the alien, then run another query for its laptops, then link them | Lots of code, easy to get wrong |
| Track what changed and write UPDATE | You must remember to save |
| SQL differs per database (`LIMIT` vs `FETCH FIRST`, `AUTO_INCREMENT` vs `IDENTITY` vs sequences) | Switching databases means rewriting SQL |
| Connection, statement, result set must be closed; checked `SQLException` everywhere | Boilerplate |

---

## 3. What is ORM?

**ORM = Object–Relational Mapping**: a technique (and the tools that implement it) that **maps Java classes to database tables** so you work with objects and the tool generates and runs the SQL.

The lecturer's whiteboard idea:

```
        Java (object world)                     Database (relational world)
  ┌──────────────────────────────┐        ┌──────────────────────────────┐
  │ class Alien                  │ ─────► │ table alien                  │
  │   int aid;                   │ ─────► │   column aid (primary key)   │
  │   String aname;              │ ─────► │   column aname               │
  │   String tech;               │ ─────► │   column tech                │
  │                              │        │                              │
  │ object a1 = (101,Navin,Java) │ ─────► │ one row: 101 | Navin | Java  │
  └──────────────────────────────┘        └──────────────────────────────┘
                  ▲                                     ▲
                  └──────────── ORM tool ───────────────┘
                    (Hibernate, EclipseLink, ...)
```

| Java (object world) | Database (relational world) |
|---|---|
| Class | Table |
| Object (instance) | Row (record) |
| Field / property | Column |
| Field type (`int`, `String`, `LocalDate`) | Column type (`integer`, `varchar`, `date`) |
| Object identity / id field | Primary key |
| Reference to another object (`alien.getLaptops()`) | Foreign key + join |
| `List<Laptop>` | Rows in another table pointing back with a foreign key |
| Inheritance (`class Student extends Person`) | No direct equivalent (strategies, section 4) |

With an ORM, saving and loading look like this (real code from the demo, section 18):

```java
em.persist(new Alien(101, "Navin", "Java"));     // ORM writes: insert into alien (alien_name,tech,aid) values (?,?,?)
Alien x = em.find(Alien.class, 101);             // ORM writes: select ... from alien a1_0 where a1_0.aid=?
x.setTech("Spring Boot");                        // at commit ORM writes: update alien set alien_name=?,tech=? where aid=?
```

No SQL strings, no `ResultSet`, no column copying.

**C++ comparison**: think of serialization. In CP you'd write `cout << a.aid << a.name` and `cin >> a.aid >> a.name` by hand for every struct. That's JDBC. An ORM is a library that knows each struct's layout (from annotations) and writes both directions for you. C++ ORMs exist too (ODB, sqlpp11 is a type-safe SQL builder), but they're much less common than in Java.

---

## 4. The object–relational impedance mismatch

The two worlds were designed with different ideas, so mapping is not just "copy fields". These differences are called the **object–relational impedance mismatch** (term borrowed from electrical engineering). An ORM's job is to hide them.

| Mismatch | Object world | Relational world | How ORM handles it |
|---|---|---|---|
| **Granularity** | Many small classes: `Alien` has an `Address` object | One table can be wide; you may not want an `address` table | `@Embeddable Address` + `@Embedded`: its fields become columns of `alien` |
| **Inheritance** | `Student extends Person` | Tables can't inherit | Strategies: single table (+ type column), table per class, joined tables (`@Inheritance`) |
| **Identity** | Two meanings: `a == b` (same object) and `a.equals(b)` | One meaning: same primary key | Persistence context guarantees one object per row (demo step 2: `same object? true`) |
| **Associations** | References are one-way: `alien.laptops`; a back-reference needs a second field | Foreign keys are naturally two-way (join from either side); many-to-many needs a join table | `@OneToMany`, `@ManyToOne`, `@ManyToMany` + `@JoinTable`, `mappedBy` |
| **Navigation / data access** | Walk the graph: `alien.getLaptops().get(0).getBrand()` | Better to fetch exactly what you need in one query with joins | Lazy loading (load on access) and fetch joins. Done badly, this gives the **N+1 problem** (section 15) |
| **Types** | `boolean`, `enum`, `LocalDate`, `BigDecimal`, `UUID` | DB-specific types | Type mapping + dialects; `@Enumerated`, converters |
| **Naming** | `camelCase` (`alienName`) | `snake_case` (`alien_name`) often | `@Column(name=...)` or a naming strategy (Spring Boot converts camelCase to snake_case by default) |

---

## 5. How an ORM works inside

```
Your code:  em.persist(alien) / em.find(Alien.class, 101) / "select a from Alien a"
                 │
                 ▼
   ORM (Hibernate)
     1. Metadata: reads @Entity/@Id/@Column (or XML) once at startup,
        using reflection → knows class ↔ table, field ↔ column
     2. Persistence context: remembers loaded objects + a snapshot of their values
     3. SQL generation: builds SQL for the configured database DIALECT
     4. Uses JDBC to send it (a connection pool gives the connections)
     5. Maps ResultSet rows back to objects (calls the no-arg constructor, sets fields)
                 │
                 ▼
   JDBC driver (h2, postgresql, mysql-connector-j ...)
                 │
                 ▼
   Database
```

Key point: **ORM does not replace JDBC; it is built on top of JDBC.** That's why the PostgreSQL driver is still a dependency in the lecturer's Hibernate `pom.xml` (`org.postgresql:postgresql`).

Startup log from the demo shows these pieces:

```
INFO: HHH000001: Hibernate ORM core version 7.4.18.Final
WARN: HHH10001002: Using built-in connection pool (not intended for production use)
INFO: HHH10001005: Database info:
	Database JDBC URL [jdbc:h2:mem:ormdemo;DB_CLOSE_DELAY=-1]
	Database driver: H2 JDBC Driver
	Database dialect: H2Dialect
	Autocommit mode: false
	Isolation level: READ_COMMITTED
```

The dialect was detected automatically from the connection. Production apps use a real connection pool (HikariCP, which Spring Boot adds by default).

---

## 6. ORM tools (Java and beyond)

| Tool | Type | Notes |
|---|---|---|
| **Hibernate ORM** | Full ORM, JPA implementation | Most used. Started 2001 (Gavin King), now Red Hat/IBM, open source. Spring Boot's default JPA provider. **Next part of the course.** |
| **EclipseLink** | Full ORM, JPA implementation | Grew out of Oracle **TopLink**; the reference implementation of JPA (Eclipse Foundation) |
| Apache OpenJPA | Full ORM, JPA implementation | Older, little activity |
| DataNucleus | JPA + JDO implementation | Also supports non-relational stores |
| **MyBatis** (formerly iBatis) | **SQL mapper**, not a full ORM | You write the SQL (XML or annotations); MyBatis maps results to objects |
| jOOQ | Type-safe SQL builder | Generates Java classes from the schema; you write SQL in Java syntax |
| Spring JDBC (`JdbcTemplate`, `JdbcClient`) | Thin JDBC helper | Removes boilerplate, you still write SQL (course part 14) |
| Spring Data JDBC | Simple object mapping, no lazy loading/caching | Lighter alternative to JPA |
| **Spring Data JPA** | Layer **on top of** JPA/Hibernate | Generates repository code: `repo.save()`, `findByTech(...)` (course part 15) |

Same idea in other languages: Django ORM and SQLAlchemy (Python), Entity Framework (C#), ActiveRecord (Ruby on Rails), Sequelize, TypeORM, Prisma (JavaScript/TypeScript), GORM (Go), ODB (C++).

---

## 7. JPA: the specification vs Hibernate the implementation

**JPA** (Java Persistence API, renamed **Jakarta Persistence** in 2019+) is a **specification**: a set of interfaces and annotations (`jakarta.persistence.*`) that says *how* ORM should look in Java. It contains no real ORM engine. **Hibernate**, **EclipseLink** and others **implement** it.

You already know this pattern:

| Specification (interfaces) | Implementation (the code that does the work) |
|---|---|
| JDBC API (`java.sql.Connection`, `Statement`) | PostgreSQL driver, MySQL driver |
| Servlet API (`jakarta.servlet.*`) | Tomcat, Jetty |
| **JPA (`jakarta.persistence.*`)** | **Hibernate, EclipseLink** |
| Core Java: an `interface` | the `class` that `implements` it |

Code written only against `jakarta.persistence` (`EntityManager`, `@Entity`) can switch from Hibernate to EclipseLink by changing the dependency. Hibernate also has its **own native API** (`SessionFactory`, `Session`), which is older than JPA and has extra features. The lecturer's Hibernate part uses the native API (`Configuration` → `SessionFactory` → `Session`); this demo uses the JPA API (`EntityManagerFactory` → `EntityManager`). They map one-to-one:

| JPA (standard) | Hibernate native | Role |
|---|---|---|
| `EntityManagerFactory` | `SessionFactory` | Heavy, one per database, created at startup, thread-safe |
| `EntityManager` | `Session` | Light, one per unit of work/request, **not** thread-safe; holds the persistence context |
| `EntityTransaction` | `Transaction` | begin / commit / rollback |
| `persist`, `find`, `merge`, `remove` | same (`Session` extends `EntityManager` since Hibernate 5.2) | |
| JPQL | HQL (superset of JPQL) | Object query language |
| `persistence.xml` / `PersistenceConfiguration` | `hibernate.cfg.xml` / `Configuration` | Settings |

The layers in a Spring Boot app:

```
Your code ──► Spring Data JPA  (interfaces like JpaRepository: save(), findAll(), findByTech())
                  │
                  ▼
              JPA / Jakarta Persistence (EntityManager, @Entity)   ← specification
                  │
                  ▼
              Hibernate ORM                                         ← implementation
                  │
                  ▼
              JDBC + driver + connection pool (HikariCP)
                  │
                  ▼
              Database
```

### History (versions you'll see in imports and poms)

| Version | Year | What changed |
|---|---|---|
| JPA 1.0 | 2006 | First version (JSR 220, part of EJB 3.0), inspired by Hibernate |
| JPA 2.0 | 2009 | Criteria API, element collections, orphan removal |
| JPA 2.1 | 2013 | Stored procedures, attribute converters, entity graphs |
| JPA 2.2 | 2017 | Java 8 date/time types, `Stream` results |
| **Jakarta Persistence 3.0** | 2020 | Package renamed **`javax.persistence` → `jakarta.persistence`** (Java EE moved to the Eclipse Foundation) |
| 3.1 | 2022 | `UUID` ids, new JPQL functions |
| **3.2** | 2024 | Records as embeddables, `PersistenceConfiguration` (config in code, used in this demo), more JPQL. Hibernate 7 implements it. |
| 4.0 | in progress | Milestones on Maven Central (4.0.0-M8 at the time of writing) |

Hibernate milestones: 3.x (2005, annotations), 5.x (Java 8), 6.0 (2022, Jakarta packages, new query engine), **7.0** (2025, Jakarta Persistence 3.2, switched to the Apache 2.0 license). The lecturer uses `hibernate-core 7.0.0.Beta3` (Maven groupId `org.hibernate.orm` since 6.0, older versions used `org.hibernate`). Spring Boot 3 uses Hibernate 6.x, Spring Boot 4 uses 7.x.

> If an old tutorial says `import javax.persistence.Entity;` and your code fails to compile with Hibernate 6/7 or Spring Boot 3/4, change it to `jakarta.persistence.Entity`.

---

## 8. Mapping metadata: annotations

Mapping information can be given with **annotations** (modern) or **XML** (old Hibernate `*.hbm.xml`, JPA `orm.xml`). The demo's entities:

```java
@Entity                                   // this class <-> a table
@Table(name = "alien")
public class Alien {

    @Id                                   // primary key
    private int aid;

    @Column(name = "alien_name", nullable = false, length = 50)
    private String aname;

    private String tech;                  // no annotation: column "tech"

    @OneToMany(mappedBy = "alien", cascade = CascadeType.ALL)
    private List<Laptop> laptops = new ArrayList<>();   // relationship, not a column

    public Alien() { }                    // JPA needs a no-arg constructor
    public Alien(int aid, String aname, String tech) { this.aid = aid; this.aname = aname; this.tech = tech; }

    public void addLaptop(Laptop l) { laptops.add(l); l.setAlien(this); }
    // getters, setTech, toString ...
}

@Entity
public class Laptop {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)   // database generates the id
    private Integer lid;

    private String brand;
    private int ram;

    @ManyToOne(fetch = FetchType.LAZY)                    // foreign key column alien_aid
    private Alien alien;

    public Laptop() { }
    public Laptop(String brand, int ram) { this.brand = brand; this.ram = ram; }
    // setAlien, getBrand, toString ...
}
```

The DDL Hibernate generated from them (real output):

```sql
create table alien (aid integer not null, alien_name varchar(50) not null, tech varchar(255), primary key (aid))
create table Laptop (alien_aid integer, lid integer generated by default as identity, ram integer not null, brand varchar(255), primary key (lid))
alter table if exists Laptop add constraint FK8eop6jefn9eihslh35fdbpvro foreign key (alien_aid) references alien
```

Notice the defaults: no `@Table` → table name = class name (`Laptop`); `String` → `varchar(255)`; primitive `int` → `not null`; the `@ManyToOne` field `alien` → column `alien_aid` (field name + `_` + the other table's key).

Rules for an entity class: annotated `@Entity`; has an `@Id`; has a **no-arg constructor** (public or protected) because the ORM creates objects by reflection; not `final` (Hibernate makes subclasses called proxies for lazy loading); a top-level class.

Common annotations (all in `jakarta.persistence`):

| Annotation | Purpose |
|---|---|
| `@Entity` | Class is mapped to a table |
| `@Table(name="...")` | Custom table name |
| `@Id` | Primary key field |
| `@GeneratedValue(strategy=...)` | Let DB/ORM create the id (section 9) |
| `@Column(name, nullable, length, unique, precision, scale)` | Column details |
| `@Transient` | Field **not** stored |
| `@Enumerated(EnumType.STRING)` | Store an enum by name (the default `ORDINAL` stores 0, 1, 2… and breaks if you reorder the enum) |
| `@Lob` | Large text/binary (the lecturer's later project stores product images like this) |
| `@Embeddable` / `@Embedded` | Value object stored in the owner's table (granularity) |
| `@Convert` / `AttributeConverter` | Custom type conversion |
| `@OneToOne`, `@OneToMany`, `@ManyToOne`, `@ManyToMany` | Relationships (section 10) |
| `@JoinColumn`, `@JoinTable` | Foreign key / join table names |
| `@Inheritance(strategy=SINGLE_TABLE / JOINED / TABLE_PER_CLASS)` | Inheritance mapping |
| `@Version` | Optimistic locking: version column, detects lost updates |

The lecturer's Hibernate part goes through these step by step (`@Entity`, `@Id`, `@Table`, `@Column`, `@Transient`, embeddable, relationships, fetch types, caching).

---

## 9. Primary keys and id generation

| Strategy | Who creates the id | Notes |
|---|---|---|
| none (just `@Id`) | **You** set it (`new Alien(101, ...)`) | Lecturer's early demos |
| `IDENTITY` | Database auto-increment / identity column | MySQL `AUTO_INCREMENT`, PostgreSQL `generated ... as identity`. Simple, but the INSERT must run **immediately** to learn the id (demo below) and prevents batching inserts |
| `SEQUENCE` | Database sequence (`nextval`) | Best for PostgreSQL/Oracle: ids can be fetched in blocks, inserts can be batched |
| `TABLE` | A special table that stores counters | Portable but slow |
| `AUTO` (default) | Provider chooses | Hibernate 6+ picks `SEQUENCE` for most databases |
| `UUID` (JPA 3.1+) | Random UUID | Good for distributed systems |

Real finding from the demo (`WriteBehind.java`):

```java
em.getTransaction().begin();
em.persist(new Alien(201, "Asha", "Go"));          // assigned id
System.out.println(">> after persist(Alien), before commit");
em.persist(new Laptop("HP", 8));                   // IDENTITY id
System.out.println(">> after persist(Laptop), before commit");
em.getTransaction().commit();
```

```
>> after persist(Alien), before commit                                      ← no SQL yet: INSERT is queued
Hibernate: insert into alien (alien_name,tech,aid) values (?,?,?)            ← flushed because…
Hibernate: insert into Laptop (alien_aid,brand,ram,lid) values (?,?,?,default)  ← IDENTITY needs the DB to make the id NOW
>> after persist(Laptop), before commit
>> committed
```

---

## 10. Relationships (associations)

| Relationship | Example | Tables |
|---|---|---|
| One-to-one | `Alien` – `Passport` | Foreign key in one table (unique) |
| One-to-many / many-to-one | One `Alien` has many `Laptop`s | Foreign key `alien_aid` in **laptop** (the "many" side) |
| Many-to-many | `Student` – `Course` | Extra **join table** `student_course(student_id, course_id)` |

- **Owning side**: the side whose table holds the foreign key (`Laptop.alien`). The other side says `mappedBy = "alien"` so Hibernate doesn't create a second foreign key or join table. Without `mappedBy` on a `@OneToMany`, Hibernate creates an extra join table (`Alien_Laptop`). The lecturer shows this in the Hibernate part.
- Keep both sides in sync in Java (`addLaptop` sets both `laptops.add(l)` and `l.setAlien(this)`).
- **Fetch type** (when related data is loaded):

| Annotation | Default fetch |
|---|---|
| `@ManyToOne`, `@OneToOne` | **EAGER** (loaded with the owner) |
| `@OneToMany`, `@ManyToMany` | **LAZY** (loaded when you first touch the collection) |

  Common advice: make everything `LAZY` (as in the demo) and fetch what you need in the query.

- **Cascade** (pass operations along to related objects): `PERSIST`, `MERGE`, `REMOVE`, `REFRESH`, `DETACH`, `ALL`. With `cascade = ALL` on `Alien.laptops`, `persist(navin)` also saved both laptops, and `remove(harsh)` deleted Harsh's laptop first:

```
Hibernate: delete from Laptop where lid=?
Hibernate: delete from alien where aid=?
```

`orphanRemoval = true` additionally deletes a laptop removed from the list.

---

## 11. Persistence context and entity lifecycle

The **persistence context** is the set of entity objects an `EntityManager` (or Hibernate `Session`) is currently managing: a map from primary key to object, plus a snapshot of each object's loaded values.

Entity states:

```
      new Alien(...)
           │
           ▼
     ┌───────────┐   persist()    ┌───────────┐  remove()   ┌──────────┐
     │ TRANSIENT │ ─────────────► │  MANAGED  │ ──────────► │ REMOVED  │ ──commit──► row deleted
     └───────────┘                └───────────┘             └──────────┘
     not known to ORM,      find()/query ─┘  ▲   │
     not in DB                               │   │ close() / clear() / detach()
                                  merge()    │   ▼
                                         ┌───────────┐
                                         │ DETACHED  │  has an id, was managed,
                                         └───────────┘  changes are NOT tracked
```

| State | In persistence context? | Row in DB? | Changes saved automatically? |
|---|---|---|---|
| Transient | No | No | No |
| Managed (persistent) | Yes | Yes (or will be at flush) | **Yes** (dirty checking) |
| Detached | No (EM closed/cleared) | Yes | No, unless you `merge()` it back |
| Removed | Yes, marked for deletion | Until flush/commit | Deleted at flush |

`EntityManager` methods: `persist(e)`, `find(Class, id)`, `getReference(Class, id)` (lazy proxy), `merge(e)` (copy a detached object's state into a managed one), `remove(e)`, `refresh(e)` (reload from DB), `detach(e)`, `clear()`, `contains(e)`, `flush()`, `createQuery(...)`, `createNativeQuery(...)`.

From the demo: after `em.remove(h)` and commit, `em.contains(h)` printed `false`.

### Flush and write-behind

Hibernate **queues** INSERT/UPDATE/DELETE and sends them at **flush** time, as late as possible, so it can order and batch them. Flush happens:

1. At `commit()`
2. Before a query that might read the changed tables (so the query sees your changes)
3. When you call `em.flush()`
4. Immediately for `IDENTITY` inserts (section 9)

A **transaction** is still needed for writes: the demo calls `em.getTransaction().begin()` / `commit()`. In Spring, `@Transactional` does this for you.

---

## 12. Dirty checking: updates without an update call

Real demo step 3:

```java
em.getTransaction().begin();
x.setTech("Spring Boot");          // x is MANAGED (loaded with em.find)
em.getTransaction().commit();
```

```
Hibernate: update alien set alien_name=?,tech=? where aid=?
```

At flush, Hibernate compares each managed object with the snapshot it took when loading. Anything changed is "dirty" and gets an UPDATE. Notes:
- By default the UPDATE sets **all** columns (`alien_name` too), so Hibernate can reuse one prepared statement. Hibernate's `@DynamicUpdate` on the class makes it update only the changed columns.
- It only works for **managed** objects. Changing a detached object does nothing until `merge()`.

---

## 13. First-level cache and identity guarantee

Real demo step 2:

```java
Alien x = em.find(Alien.class, 101);
Alien y = em.find(Alien.class, 101);      // no second SELECT
System.out.println(x + "  same object? " + (x == y));
```

```
Hibernate: select a1_0.aid,a1_0.alien_name,a1_0.tech from alien a1_0 where a1_0.aid=?
Alien{aid=101, aname='Navin', tech='Java'}  same object? true
```

- **First-level cache** = the persistence context itself. Always on, one per `EntityManager`/`Session`, gone when it closes.
- It also solves the **identity** mismatch: inside one persistence context, one row ↔ exactly one Java object, so `==` works.
- **Second-level cache**: optional, shared by all sessions of a `SessionFactory` (providers: Ehcache, Caffeine/JCache, Infinispan). Covered in the Hibernate part.
- C++ analogy: an `unordered_map<int, Alien*>` checked before going to the database.

---

## 14. Querying: JPQL/HQL, Criteria, native SQL

| Way | Example | Checked when |
|---|---|---|
| `find` by id | `em.find(Alien.class, 101)` | compile time |
| **JPQL** (JPA) / **HQL** (Hibernate, superset) | `select a from Alien a where a.tech = :tech` | when the app starts / query is created |
| Criteria API (JPA 2.0+) | `cb.equal(root.get("tech"), "Java")` built in Java code | compile time (with metamodel) |
| Native SQL | `em.createNativeQuery("select count(*) from laptop")` | at runtime by the DB |
| Spring Data JPA derived queries | `List<Alien> findByTech(String tech)` (later part) | at startup |

JPQL uses **class and field names**, not table and column names. Hibernate translates them to SQL for the configured dialect. Real demo step 4:

```java
List<Alien> javaDevs = em.createQuery(
        "select a from Alien a where a.tech = :tech order by a.aid", Alien.class)
        .setParameter("tech", "Java").getResultList();
```

```
Hibernate: select a1_0.aid,a1_0.alien_name,a1_0.tech from alien a1_0 where a1_0.tech=? order by a1_0.aid
[Alien{aid=103, aname='Harsh', tech='Java'}]
```

(Only Harsh, because step 3 had already changed Navin's tech to "Spring Boot".) `a.aname` in JPQL became `alien_name` in SQL because of `@Column(name = "alien_name")`. `:tech` is a **named parameter**; it becomes a JDBC `?`, so it's safe from SQL injection, like `PreparedStatement`. HQL also allows the short form `from Alien` (used in step 5).

---

## 15. Lazy loading and the N+1 select problem

Real demo step 5 (`laptops` is LAZY):

```java
List<Alien> all = em.createQuery("from Alien order by aid", Alien.class).getResultList();   // 1 query
for (Alien a : all)
    System.out.println(a.getAname() + " -> " + a.getLaptops().size() + " laptops");       // +1 query each
```

```
Hibernate: select a1_0.aid,a1_0.alien_name,a1_0.tech from alien a1_0 order by a1_0.aid
Hibernate: select l1_0.alien_aid,l1_0.lid,l1_0.brand,l1_0.ram from Laptop l1_0 where l1_0.alien_aid=?
Navin -> 2 laptops
Hibernate: select l1_0.alien_aid,l1_0.lid,l1_0.brand,l1_0.ram from Laptop l1_0 where l1_0.alien_aid=?
Kiran -> 0 laptops
Hibernate: select l1_0.alien_aid,l1_0.lid,l1_0.brand,l1_0.ram from Laptop l1_0 where l1_0.alien_aid=?
Harsh -> 1 laptops
```

**1 query for the aliens + N queries (one per alien) for laptops = N+1.** Fine for 3 rows, terrible for 10,000. It's the most common ORM performance bug, and it's invisible unless you log SQL.

Fix with a **fetch join** (demo step 6), which gives one query:

```java
em.createQuery("select distinct a from Alien a left join fetch a.laptops order by a.aid", Alien.class)
```

```
Hibernate: select distinct a1_0.aid,a1_0.alien_name,l1_0.alien_aid,l1_0.lid,l1_0.brand,l1_0.ram,a1_0.tech
           from alien a1_0 left join Laptop l1_0 on a1_0.aid=l1_0.alien_aid order by a1_0.aid
Navin -> [Laptop{lid=1, brand='Asus', ram=16}, Laptop{lid=2, brand='Dell', ram=32}]
Kiran -> []
Harsh -> [Laptop{lid=3, brand='Apple', ram=8}]
```

Other fixes: entity graphs (`@EntityGraph` in Spring Data), Hibernate `@BatchSize` (loads collections for many owners in one `IN (...)` query).

**`LazyInitializationException`**: touching a lazy collection **after** the `EntityManager`/`Session` is closed (the object is detached, so there's nothing to load it with). Fix: fetch it in the query, or access it inside the transaction.

Making everything EAGER is **not** the fix: then every load of an alien drags in laptops even when you don't need them, and eager collections can still cause N+1 through queries.

---

## 16. Schema generation and dialects

**Schema generation** (Hibernate property `hibernate.hbm2ddl.auto`, JPA `jakarta.persistence.schema-generation.database.action`, Spring Boot `spring.jpa.hibernate.ddl-auto`):

| Value | Effect | Use |
|---|---|---|
| `none` | Do nothing | Production (default in Spring Boot for real databases) |
| `validate` | Check tables match entities, fail at startup if not | Production safety check |
| `update` | Add missing tables/columns, never drops | Development (lecturer uses it); not safe for production |
| `create` | Drop and create at startup | Tests/demos |
| `create-drop` | Create at startup, drop at shutdown | Demo here (`Action.CREATE_DROP`); Spring Boot default for embedded H2 |

In production, schema changes are versioned SQL scripts run by **Flyway** or **Liquibase**.

**Dialect**: a Hibernate class that knows one database's SQL flavour (`H2Dialect`, `PostgreSQLDialect`, `MySQLDialect`, `OracleDialect`…). Same entity code, different SQL:

| Need | PostgreSQL | MySQL | Oracle |
|---|---|---|---|
| auto id | `generated by default as identity` / sequence | `auto_increment` | identity / sequence |
| first 10 rows | `limit 10` | `limit 10` | `fetch first 10 rows only` |
| string type | `varchar` | `varchar` | `varchar2` |

Modern Hibernate detects the dialect from the JDBC connection (demo log: `Database dialect: H2Dialect`), so you rarely set it. To switch the demo to PostgreSQL you'd change only the JDBC URL/credentials and the driver dependency, not the entity code or JPQL.

Logging SQL (do this while learning so you see N+1 and extra queries):

| Where | Setting |
|---|---|
| Hibernate | `hibernate.show_sql=true`, `hibernate.format_sql=true` |
| JPA 3.2 config in code | `.showSql(true, false, false)` (show, format, highlight) |
| Spring Boot | `spring.jpa.show-sql=true` (or logger `org.hibernate.SQL=debug`) |

---

## 17. Advantages and disadvantages

| Advantages | Disadvantages |
|---|---|
| Far less code: no SQL strings, no `ResultSet` mapping | Another big thing to learn (states, flushing, fetching, caching) |
| Work in objects; relationships are just fields | Hidden SQL: N+1 and over-fetching happen silently |
| Database independence (dialects) | Generated SQL can be slower than hand-tuned SQL for complex reports |
| Automatic dirty checking, cascades, schema generation | Bulk operations (update 1M rows) are better done in SQL |
| Caching (first- and second-level) | Startup cost (metadata, proxies) |
| Parameter binding, so less SQL injection risk | Debugging "why is this query happening?" needs SQL logging |
| Standard API (JPA) across providers | Leaky abstraction: you still need to understand SQL and indexes |

When **not** to use a full ORM: heavy reporting/analytics, complex SQL with window functions, very high-throughput bulk processing, or a database you don't control the design of. Use JDBC/`JdbcClient`, MyBatis or jOOQ there, or native queries inside the ORM. Many real projects mix both.

---

## 18. The complete demo: files and how to run it

```
orm-demo/
├── pom.xml
└── src/main/java/com/telusko/orm/
    ├── Alien.java          entity (section 8)
    ├── Laptop.java         entity (section 8)
    ├── JdbcWay.java        JDBC version (section 2)
    ├── OrmWay.java         Hibernate/JPA version (below)
    └── WriteBehind.java    flush timing (section 9)
```

`pom.xml`:

```xml
<project xmlns="http://maven.apache.org/POM/4.0.0">
  <modelVersion>4.0.0</modelVersion>
  <groupId>com.telusko</groupId>
  <artifactId>orm-demo</artifactId>
  <version>1.0-SNAPSHOT</version>
  <properties>
    <maven.compiler.release>25</maven.compiler.release>
    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
  </properties>
  <dependencies>
    <dependency>
      <groupId>org.hibernate.orm</groupId>
      <artifactId>hibernate-core</artifactId>
      <version>7.4.18.Final</version>       <!-- brings jakarta.persistence-api 3.2.0 -->
    </dependency>
    <dependency>
      <groupId>com.h2database</groupId>
      <artifactId>h2</artifactId>           <!-- in-memory DB: no install, no password -->
      <version>2.5.252</version>
    </dependency>
  </dependencies>
</project>
```

`OrmWay.java`:

```java
package com.telusko.orm;

import jakarta.persistence.*;
import org.hibernate.jpa.HibernatePersistenceConfiguration;
import org.hibernate.tool.schema.Action;
import java.util.List;

public class OrmWay {

    static void step(String s) { System.out.println("\n===== " + s + " ====="); }

    public static void main(String[] args) {
        EntityManagerFactory emf = new HibernatePersistenceConfiguration("demo")
                .managedClass(Alien.class)
                .managedClass(Laptop.class)
                .jdbcUrl("jdbc:h2:mem:ormdemo;DB_CLOSE_DELAY=-1")
                .jdbcCredentials("sa", "")
                .schemaToolingAction(Action.CREATE_DROP)   // Hibernate creates the tables
                .showSql(true, false, false)                // print every SQL statement
                .createEntityManagerFactory();

        step("1. persist: no SQL written by us");
        EntityManager em = emf.createEntityManager();
        em.getTransaction().begin();
        Alien navin = new Alien(101, "Navin", "Java");        // TRANSIENT
        navin.addLaptop(new Laptop("Asus", 16));
        navin.addLaptop(new Laptop("Dell", 32));
        em.persist(navin);                                    // MANAGED
        em.persist(new Alien(102, "Kiran", "Python"));
        Alien harsh = new Alien(103, "Harsh", "Java");
        harsh.addLaptop(new Laptop("Apple", 8));
        em.persist(harsh);
        em.getTransaction().commit();
        em.close();                                           // objects become DETACHED

        step("2. find twice in one EntityManager");
        em = emf.createEntityManager();
        Alien x = em.find(Alien.class, 101);
        Alien y = em.find(Alien.class, 101);                  // first-level cache
        System.out.println(x + "  same object? " + (x == y));

        step("3. dirty checking: only a setter, no update call");
        em.getTransaction().begin();
        x.setTech("Spring Boot");
        em.getTransaction().commit();
        em.close();

        step("4. JPQL: query on classes and fields, not tables");
        em = emf.createEntityManager();
        List<Alien> javaDevs = em.createQuery(
                "select a from Alien a where a.tech = :tech order by a.aid", Alien.class)
                .setParameter("tech", "Java").getResultList();
        System.out.println(javaDevs);

        step("5. lazy loading and the N+1 problem");
        List<Alien> all = em.createQuery("from Alien order by aid", Alien.class).getResultList();
        for (Alien a : all)
            System.out.println(a.getAname() + " -> " + a.getLaptops().size() + " laptops");
        em.close();

        step("6. fix with join fetch: one query");
        em = emf.createEntityManager();
        List<Alien> fetched = em.createQuery(
                "select distinct a from Alien a left join fetch a.laptops order by a.aid", Alien.class).getResultList();
        for (Alien a : fetched)
            System.out.println(a.getAname() + " -> " + a.getLaptops());
        em.close();

        step("7. native SQL still possible");
        em = emf.createEntityManager();
        Object count = em.createNativeQuery("select count(*) from laptop").getSingleResult();
        System.out.println("laptops in table: " + count);

        step("8. remove (cascade deletes the laptops too)");
        em.getTransaction().begin();
        Alien h = em.find(Alien.class, 103);
        em.remove(h);                                         // REMOVED
        em.getTransaction().commit();
        System.out.println("contains after remove? " + em.contains(h));
        em.close();

        emf.close();
    }
}
```

`HibernatePersistenceConfiguration` (Hibernate 7) extends JPA 3.2's `PersistenceConfiguration`, so no XML file is needed. The lecturer's Hibernate part instead uses Hibernate's classic `hibernate.cfg.xml` + `new Configuration().configure()`.

Run (from the `orm-demo` folder):

```bash
# Linux / macOS
mvn compile exec:java -Dexec.mainClass=com.telusko.orm.JdbcWay
mvn compile exec:java -Dexec.mainClass=com.telusko.orm.OrmWay
```
```bat
:: Command Prompt
mvn compile exec:java -Dexec.mainClass=com.telusko.orm.JdbcWay
mvn compile exec:java -Dexec.mainClass=com.telusko.orm.OrmWay
```
```powershell
# PowerShell: quote the -D argument
mvn compile exec:java "-Dexec.mainClass=com.telusko.orm.JdbcWay"
mvn compile exec:java "-Dexec.mainClass=com.telusko.orm.OrmWay"
```

Or in VS Code/IntelliJ: open the folder as a Maven project and click **Run** above `main`.

Full SQL log of `OrmWay` (startup INFO lines removed):

```
Hibernate: drop table if exists alien cascade
Hibernate: drop table if exists Laptop cascade
Hibernate: create table alien (aid integer not null, alien_name varchar(50) not null, tech varchar(255), primary key (aid))
Hibernate: create table Laptop (alien_aid integer, lid integer generated by default as identity, ram integer not null, brand varchar(255), primary key (lid))
Hibernate: alter table if exists Laptop add constraint FK8eop6jefn9eihslh35fdbpvro foreign key (alien_aid) references alien
===== 1. persist: no SQL written by us =====
Hibernate: insert into alien (alien_name,tech,aid) values (?,?,?)
Hibernate: insert into Laptop (alien_aid,brand,ram,lid) values (?,?,?,default)
Hibernate: insert into Laptop (alien_aid,brand,ram,lid) values (?,?,?,default)
Hibernate: insert into alien (alien_name,tech,aid) values (?,?,?)
Hibernate: insert into alien (alien_name,tech,aid) values (?,?,?)
Hibernate: insert into Laptop (alien_aid,brand,ram,lid) values (?,?,?,default)
===== 2. find twice in one EntityManager =====
Hibernate: select a1_0.aid,a1_0.alien_name,a1_0.tech from alien a1_0 where a1_0.aid=?
Alien{aid=101, aname='Navin', tech='Java'}  same object? true
===== 3. dirty checking: only a setter, no update call =====
Hibernate: update alien set alien_name=?,tech=? where aid=?
===== 4. JPQL: query on classes and fields, not tables =====
Hibernate: select a1_0.aid,a1_0.alien_name,a1_0.tech from alien a1_0 where a1_0.tech=? order by a1_0.aid
[Alien{aid=103, aname='Harsh', tech='Java'}]
===== 5. lazy loading and the N+1 problem =====
   (1 select for aliens + 3 selects for laptops, section 15)
===== 6. fix with join fetch: one query =====
   (1 select with left join, section 15)
===== 7. native SQL still possible =====
Hibernate: select count(*) from laptop
laptops in table: 3
===== 8. remove (cascade deletes the laptops too) =====
Hibernate: select a1_0.aid,a1_0.alien_name,a1_0.tech from alien a1_0 where a1_0.aid=?
Hibernate: select l1_0.alien_aid,l1_0.lid,l1_0.brand,l1_0.ram from Laptop l1_0 where l1_0.alien_aid=?
Hibernate: delete from Laptop where lid=?
Hibernate: delete from alien where aid=?
contains after remove? false
Hibernate: drop table if exists alien cascade
Hibernate: drop table if exists Laptop cascade
```

The SQL Hibernate writes is the same SQL you wrote by hand in the JDBC part. It's still JDBC underneath, just generated.

---

## 19. What comes next in the course

| Part | What you'll use |
|---|---|
| [11 Hibernate](11_hibernate.md) | Hibernate's native API: `hibernate.cfg.xml` (driver, URL, user, password, dialect, `hbm2ddl.auto`, `show_sql`), `Configuration` → `SessionFactory` → `Session` → `Transaction`, `persist`/`get`/`merge`/`remove`, annotations, embeddables, relationships, eager/lazy, caching, HQL. Lecturer's demos use PostgreSQL (`jdbc:postgresql://localhost:5432/telusko`) |
| 14 Spring JDBC | `JdbcTemplate`: SQL by hand, less boilerplate (the non-ORM path) |
| 15 Spring Data JPA | `interface AlienRepo extends JpaRepository<Alien, Integer>`: Spring writes the data-access code, Hibernate runs it |
| 16 Spring Boot MVC project | The REST e-commerce project from the previous part, with JPA + H2 replacing the `ArrayList` |

Preview of the lecturer's first Hibernate code (`Hibernate_Demo_02`), so the names are familiar:

```java
Alien a1 = new Alien();
a1.setAid(101);
a1.setAname("Navin");
a1.setTech("Java");

Configuration config = new Configuration();
config.configure();                                   // reads hibernate.cfg.xml
SessionFactory factory = config.buildSessionFactory();
Session session = factory.openSession();
session.persist(a1);
```

This first version can't save anything yet: `Alien` has no `@Entity` (and isn't registered with the configuration), and there's no transaction or commit. Tested with Hibernate 7.4 on an unmapped class, `persist` fails straight away:

```
java.lang.IllegalArgumentException: Unknown entity type 'com.telusko.orm.NotEntity$Plain' ('Plain' is not annotated '@Entity')
```

The lecturer fixes these step by step in the Hibernate part (`@Entity`, `config.addAnnotatedClass(Alien.class)`, `session.beginTransaction()` … `commit()`). Sections 8 and 11 above explain why each one is needed.

---

## Quick Revision

| Topic | Key point |
|---|---|
| ORM | Object–Relational Mapping: tool maps classes ↔ tables and generates SQL |
| Mapping | Class → table, object → row, field → column, id → primary key, reference → foreign key |
| Why | JDBC needs hand-written SQL + manual copying between objects and `ResultSet` |
| Impedance mismatch | Granularity, inheritance, identity, associations, navigation (+ types, naming) |
| Built on JDBC | ORM generates SQL and sends it with JDBC; driver still needed |
| Tools | Hibernate (most used), EclipseLink (from TopLink), OpenJPA; MyBatis = SQL mapper; jOOQ = SQL builder |
| JPA / Jakarta Persistence | Specification (interfaces + annotations, `jakarta.persistence`); Hibernate implements it |
| `javax` → `jakarta` | Since Jakarta Persistence 3.0 (2020); Hibernate 6+, Spring Boot 3+ |
| Versions | Hibernate 7 = Jakarta Persistence 3.2; Boot 3 → Hibernate 6, Boot 4 → Hibernate 7 |
| JPA ↔ Hibernate names | `EntityManagerFactory` ↔ `SessionFactory`, `EntityManager` ↔ `Session`, JPQL ↔ HQL |
| Entity rules | `@Entity`, `@Id`, no-arg constructor, not final |
| Id generation | assigned, `IDENTITY` (immediate insert), `SEQUENCE`, `TABLE`, `AUTO`, `UUID` |
| Relationships | `@OneToOne`, `@OneToMany(mappedBy)`, `@ManyToOne` (owns FK), `@ManyToMany` (join table) |
| Fetch defaults | `*ToOne` EAGER, `*ToMany` LAZY |
| Cascade | Pass persist/remove/… to related objects; `ALL`, `orphanRemoval` |
| Entity states | Transient → Managed → Detached / Removed |
| Persistence context | Managed objects of one `EntityManager`/`Session` = first-level cache; one object per row (`==` works) |
| Write-behind / flush | SQL queued, sent at commit/flush/before queries; IDENTITY inserts at once |
| Dirty checking | Change a managed object's field → UPDATE at flush, no save call |
| JPQL / HQL | Queries on entities and fields; named parameters `:tech` |
| N+1 problem | 1 query for parents + 1 per parent for lazy children; fix with `join fetch`, entity graph, batch size |
| `LazyInitializationException` | Touching a lazy collection after the session/EM is closed |
| `ddl-auto` | none, validate, update, create, create-drop; production uses Flyway/Liquibase |
| Dialect | Database-specific SQL flavour, auto-detected |
| Downsides | Hidden SQL, N+1, learning curve, bulk/report queries better in SQL |

---

## Check Yourself

1. What does ORM stand for, and what problem does it solve compared to JDBC?
<details><summary>Answer</summary>Object–Relational Mapping. With JDBC you write every SQL statement and copy values between objects and `PreparedStatement`/`ResultSet` by hand. An ORM maps classes to tables once (annotations/XML) and generates and runs the SQL for saving, loading, updating and deleting objects.</details>

2. Map these Java concepts to database concepts: class, object, field, object reference, `List<Laptop>` inside `Alien`.
<details><summary>Answer</summary>Class → table; object → row; field → column; reference → foreign key; `List<Laptop>` → rows in the laptop table whose foreign key points to the alien (one-to-many).</details>

3. Does an ORM replace JDBC? Why is the PostgreSQL driver still in the lecturer's Hibernate pom?
<details><summary>Answer</summary>No. The ORM is built on top of JDBC: it generates SQL and sends it through a JDBC connection, so a JDBC driver for the database is still required.</details>

4. Name and explain three parts of the object–relational impedance mismatch.
<details><summary>Answer</summary>Any three of: <b>Granularity</b>: many small classes vs fewer tables (solved with embeddables). <b>Inheritance</b>: classes inherit, tables don't (inheritance strategies). <b>Identity</b>: `==` vs `equals` vs primary key (persistence context gives one object per row). <b>Associations</b>: one-way references vs foreign keys, join tables for many-to-many. <b>Navigation</b>: walking an object graph vs fetching with joins (risk of N+1).</details>

5. What is the difference between JPA and Hibernate?
<details><summary>Answer</summary>JPA (Jakarta Persistence) is a specification: interfaces and annotations in `jakarta.persistence`. Hibernate is an implementation of it (with its own native API and extras too). Like the JDBC API vs a database driver, or an interface vs the class that implements it.</details>

6. An old tutorial's code `import javax.persistence.Entity;` doesn't compile with Spring Boot 3/4. Why?
<details><summary>Answer</summary>Since Jakarta Persistence 3.0 (2020), the package is `jakarta.persistence`. Hibernate 6+/Spring Boot 3+ use the new package, so change the imports to `jakarta.persistence.*`.</details>

7. Give the Hibernate-native names for `EntityManagerFactory`, `EntityManager` and JPQL.
<details><summary>Answer</summary>`SessionFactory`, `Session`, HQL (a superset of JPQL).</details>

8. Why must an entity have a no-arg constructor and not be `final`?
<details><summary>Answer</summary>The ORM creates objects by reflection when loading rows (needs a no-arg constructor), and Hibernate creates subclass proxies for lazy loading (impossible for a final class).</details>

9. What are the four entity states? Which one has its changes saved automatically?
<details><summary>Answer</summary>Transient (new, unknown to the ORM), Managed/persistent (in a persistence context), Detached (was managed, context closed), Removed (scheduled for deletion). Only managed entities have changes saved automatically, through dirty checking.</details>

10. In the demo, `x.setTech("Spring Boot")` followed by `commit()` produced an UPDATE although no update method was called. What is this feature, and what's in the UPDATE?
<details><summary>Answer</summary>Dirty checking: at flush, Hibernate compares managed objects to the snapshot taken when they were loaded and writes UPDATEs for changes. By default it updates all columns (`update alien set alien_name=?,tech=? where aid=?`); `@DynamicUpdate` limits it to changed columns.</details>

11. Two `em.find(Alien.class, 101)` calls in the same EntityManager: how many SELECTs, and is `x == y`?
<details><summary>Answer</summary>One SELECT. The second call is answered from the first-level cache (persistence context), and `x == y` is `true` because there's one object per row inside a persistence context.</details>

12. When does Hibernate actually send an INSERT after `persist()`?
<details><summary>Answer</summary>Normally at flush: on commit, before a query that needs it, or on `em.flush()` (write-behind). With `GenerationType.IDENTITY` it inserts immediately, because the database must create the id. The demo showed the assigned-id Alien insert waiting until the IDENTITY Laptop persist forced a flush.</details>

13. What is the N+1 select problem? Show how the demo fixed it.
<details><summary>Answer</summary>Loading N parents with one query, then triggering one extra query per parent when accessing a lazy collection: 1 + N queries. The demo replaced it with one query: `select distinct a from Alien a left join fetch a.laptops`. Entity graphs and `@BatchSize` also help.</details>

14. What are the default fetch types, and why not just make everything EAGER?
<details><summary>Answer</summary>`@ManyToOne`/`@OneToOne` are EAGER; `@OneToMany`/`@ManyToMany` are LAZY. EAGER loads related data even when not needed (slow, huge object graphs) and can still cause N+1 with queries. Better to use LAZY and fetch what you need per query.</details>

15. What causes `LazyInitializationException`?
<details><summary>Answer</summary>Accessing a not-yet-loaded lazy association on a detached entity, after its Session/EntityManager has closed, so there's no connection to load it. Fix: fetch it in the query (join fetch/entity graph) or access it inside the transaction.</details>

16. JPQL vs SQL: what does `select a from Alien a where a.aname = :n` refer to, and what makes it safe from SQL injection?
<details><summary>Answer</summary>It refers to the entity class `Alien` and its field `aname`, not to tables/columns. Hibernate translates it to SQL (e.g. column `alien_name`). The named parameter `:n` is bound as a JDBC `?` parameter, not concatenated into the string.</details>

17. What does `mappedBy` do in `@OneToMany(mappedBy = "alien")`?
<details><summary>Answer</summary>It says the other side (`Laptop.alien`, the `@ManyToOne`) owns the relationship and holds the foreign key. Without it Hibernate treats the collection as a separate one-way relationship and creates an extra join table.</details>

18. List the `ddl-auto`/`hbm2ddl.auto` values. Which are safe in production?
<details><summary>Answer</summary>`none`, `validate`, `update`, `create`, `create-drop`. Only `none` and `validate` are safe in production; schema changes there are done with Flyway or Liquibase migration scripts.</details>

19. What is a dialect, and what would you change to move the demo from H2 to PostgreSQL?
<details><summary>Answer</summary>A dialect knows one database's SQL flavour (types, identity/sequences, paging syntax); Hibernate detects it from the connection. To switch: change the JDBC URL/credentials and swap the H2 dependency for the PostgreSQL driver. Entities and JPQL stay the same.</details>

20. Is MyBatis an ORM like Hibernate? When might you avoid a full ORM?
<details><summary>Answer</summary>MyBatis is a SQL mapper: you write the SQL and it maps results to objects; it doesn't generate SQL, track changes or manage entity states. Avoid a full ORM (or use native queries) for heavy reporting/analytics, complex hand-tuned SQL, or bulk updates of many rows.</details>

21. What's wrong with the lecturer's first Hibernate attempt (`session.persist(a1)` with no `@Entity`, no transaction)?
<details><summary>Answer</summary>`Alien` isn't mapped (no `@Entity`/`@Id`, not registered with `addAnnotatedClass`), so `persist` throws `IllegalArgumentException: Unknown entity type ... is not annotated '@Entity'`. And even once it's mapped, without a transaction and commit/flush nothing is written to the database. These get added step by step in the Hibernate part.</details>
