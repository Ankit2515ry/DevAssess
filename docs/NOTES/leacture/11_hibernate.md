# Hibernate

- **Video:** [starts at 34:53:11](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=125591s)
- **Lecturer's code:** [navinreddy20/hibernateyt](https://github.com/navinreddy20/hibernateyt), five projects:

| Project | Starts at | Covers |
|---|---|---|
| `Hibernate_Demo_01` | [34:53:11](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=125591s) | Maven project, dependencies (hibernate-core, postgresql) |
| `Hibernate_Demo_02` | [35:04:53](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=126293s) | `Alien` class, `hibernate.cfg.xml`, `Configuration` → `SessionFactory` → `Session`, first `persist` |
| `Hibernate_Demo_03` | [35:16:32](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=126992s) | `@Entity`, `@Id`, `addAnnotatedClass`, `Transaction`, `hbm2ddl.auto`, `show_sql` |
| `Hibernate_Demo_04` | [35:29:39](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=127779s) | Fetch (`find`, `get`, `byId().load`, `getReference`: eager vs lazy), update (`merge`), delete (`remove`) |
| `Hibernate_Demo_05` | [35:40:48](https://www.youtube.com/watch?v=q6z_UCBM5Ek&t=128448s) | `@Table`, `@Column`: different table/column names |

- **Tested here with:** JDK 25, PostgreSQL 18.4 (a throwaway server on port 5499; the lecturer uses the default 5432), the lecturer's projects with their own `hibernate-core 7.0.0.Beta3`, plus an extra project (`hibernate-more`, sections 14–21) with Hibernate **7.4.18.Final** for the topics the five demos don't reach: embeddables, relationships, fetch types, caching, HQL, the full entity lifecycle. All SQL and outputs below are copied from real runs.
- Concepts like *what ORM is*, the persistence context, dirty checking and N+1 are explained in [10_orm.md](10_orm.md). This file focuses on Hibernate's own API.

---

## 1. What Hibernate is

- **Hibernate ORM**: the most used Java ORM tool (2001, Gavin King; now maintained by Red Hat/IBM, open source, Apache 2.0 license since 7.0).
- It implements **Jakarta Persistence (JPA)** but also has its **own native API**: `Configuration`, `SessionFactory`, `Session`, `Transaction`, HQL. **The lecturer uses the native API in this part**; Spring Data JPA later hides it.
- Hibernate is built on **JDBC**: it generates SQL and sends it through the JDBC driver (that's why `postgresql` is in the pom).

| Hibernate | Jakarta Persistence / JPA | Spring Boot version that uses it |
|---|---|---|
| 5.x | JPA 2.2 (`javax.persistence`) | Spring Boot 2 |
| 6.x | 3.0 / 3.1 (`jakarta.persistence`) | Spring Boot 3 |
| **7.x** | **3.2** | Spring Boot 4 |

The lecturer uses `7.0.0.Beta3` (a pre-release); today use the latest stable 7.x (7.4.18.Final when these notes were written; 8.0 is at release-candidate stage).

---

## 2. Project setup (Demo_01)

### 2.1 Maven project

IntelliJ: **New Project → Java, Build system: Maven**, GroupId `com.telusko`, ArtifactId `Hibernate_Demo`, JDK 21. VS Code: **Java: Create Java Project → Maven → No archetype**, or from the terminal (Maven part):

```bash
# Linux / macOS / Command Prompt
mvn archetype:generate -DgroupId=com.telusko -DartifactId=Hibernate_Demo -DarchetypeArtifactId=maven-archetype-quickstart -DinteractiveMode=false
```
```powershell
# PowerShell: quote every -D argument
mvn archetype:generate "-DgroupId=com.telusko" "-DartifactId=Hibernate_Demo" "-DarchetypeArtifactId=maven-archetype-quickstart" "-DinteractiveMode=false"
```

Demo_01's `Main` is just `System.out.println("Hello World");`, to check the project runs.

### 2.2 Dependencies

The lecturer searches **mvnrepository.com** for "hibernate core" and "postgresql" and copies the `<dependency>` blocks:

```xml
<properties>
    <maven.compiler.source>21</maven.compiler.source>
    <maven.compiler.target>21</maven.compiler.target>
    <project.build.sourceEncoding>UTF-8</project.build.sourceEncoding>
</properties>
<dependencies>
    <!-- https://mvnrepository.com/artifact/org.postgresql/postgresql -->
    <dependency>
        <groupId>org.postgresql</groupId>
        <artifactId>postgresql</artifactId>
        <version>42.7.4</version>
    </dependency>
    <!-- https://mvnrepository.com/artifact/org.hibernate/hibernate-core -->
    <dependency>
        <groupId>org.hibernate</groupId>
        <artifactId>hibernate-core</artifactId>
        <version>7.0.0.Beta3</version>
    </dependency>
</dependencies>
```

- `org.hibernate:hibernate-core` is only a **relocation** POM now (Maven Central marks it "hibernate-core - relocation"): it redirects to the real coordinates **`org.hibernate.orm:hibernate-core`** (used since Hibernate 6). Write the new groupId in new projects.
- `hibernate-core` brings `jakarta.persistence-api` (the annotations), `jboss-logging`, `byte-buddy` (for proxies), `antlr4` (HQL parser) and more. See them with `mvn dependency:tree`.
- Up-to-date versions used in the extra project: `org.hibernate.orm:hibernate-core:7.4.18.Final`, `org.postgresql:postgresql:42.7.15`.

### 2.3 Database

The lecturer uses PostgreSQL with a database named `telusko` (created in pgAdmin, or with `psql`):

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

Useful `psql` commands to watch what Hibernate does: `\c telusko` (connect), `\dt` (list tables), `\d alien` (describe a table), `select * from alien;`, `\q` (quit).

---

## 3. The entity class and the first attempt (Demo_02)

`Alien.java`: a plain Java class (POJO) with private fields, getters/setters and `toString`:

```java
public class Alien {
    private int aid;
    private String aname;
    private String tech;

    public int getAid() { return aid; }
    public void setAid(int aid) { this.aid = aid; }
    public String getAname() { return aname; }
    public void setAname(String aname) { this.aname = aname; }
    public String getTech() { return tech; }
    public void setTech(String tech) { this.tech = tech; }

    @Override
    public String toString() {
        return "Alien{" + "aid=" + aid + ", aname='" + aname + '\'' + ", tech='" + tech + '\'' + '}';
    }
}
```

`Main.java` (Demo_02):

```java
Alien a1 = new Alien();
a1.setAid(101);
a1.setAname("Navin");
a1.setTech("Java");

//        hey hibernate save with a1 object

Configuration config = new Configuration();
config.configure();                                   // read hibernate.cfg.xml
SessionFactory factory = config.buildSessionFactory();
Session session = factory.openSession();
session.persist(a1);
```

Ran it (Hibernate 7.0.0.Beta3, PostgreSQL): the connection worked, then

```
Unable to locate persister: com.telusko.Alien
```

Hibernate connected to the database but **doesn't know `Alien` is something it should store**. (Newer Hibernate 7.4 says it more clearly: `Unknown entity type ... is not annotated '@Entity'`.) Demo_03 fixes it.

---

## 4. `hibernate.cfg.xml`: the configuration file

Put it in `src/main/resources/` (it ends up on the classpath root; `config.configure()` looks for exactly the name `hibernate.cfg.xml`).

```xml
<hibernate-configuration xmlns="http://www.hibernate.org/xsd/orm/cfg">
    <session-factory>
        <property name="hibernate.connection.driver_class">org.postgresql.Driver</property>
        <property name="hibernate.connection.url">jdbc:postgresql://localhost:5432/telusko</property>
        <property name="hibernate.connection.username">postgres</property>
        <property name="hibernate.connection.password">12345678</property>
        <property name="hibernate.hbm2ddl.auto">update</property>
        <property name="hibernate.show_sql">true</property>
    </session-factory>
</hibernate-configuration>
```

| Property | Meaning |
|---|---|
| `hibernate.connection.driver_class` | JDBC driver class (same as `Class.forName(...)` in the JDBC part; optional with modern drivers) |
| `hibernate.connection.url` | JDBC URL: `jdbc:postgresql://host:port/database` |
| `hibernate.connection.username` / `password` | DB login |
| `hibernate.hbm2ddl.auto` | Create/update tables from entities (section 7) |
| `hibernate.show_sql` | Print every SQL statement (`Hibernate: insert into ...`) |
| `hibernate.format_sql` | Pretty-print the SQL over several lines |
| `hibernate.highlight_sql` | Colour the SQL in the console |
| `hibernate.dialect` | Database SQL flavour, e.g. `org.hibernate.dialect.PostgreSQLDialect`. **Not needed** in modern Hibernate: it's detected from the connection (log: `Database version: 18.4`) |
| `hibernate.connection.pool_size` | Size of the built-in pool (default 20, shown in the log) |
| `hibernate.generate_statistics` | Count queries, cache hits (section 18) |
| `<mapping class="com.telusko.Alien"/>` | Register an entity in the XML instead of `addAnnotatedClass` |

The startup log shows what Hibernate understood:

```
WARN: HHH10001002: Using built-in connection pool (not intended for production use)
	Database JDBC URL [jdbc:postgresql://localhost:5499/telusko]
	Database driver: org.postgresql.Driver
	Database version: 18.4
	Autocommit mode: false
	Minimum pool size: 1
	Maximum pool size: 20
```

The warning is normal for learning. Real apps use a proper pool (HikariCP, which Spring Boot adds automatically).

Other ways to give the same settings:

| Way | Example |
|---|---|
| `hibernate.properties` on the classpath | `hibernate.connection.url=jdbc:postgresql://...` |
| In code | `new Configuration().setProperty("hibernate.show_sql", "true")` (used in section 18) |
| JPA `META-INF/persistence.xml` | `<persistence-unit name="demo">` + `Persistence.createEntityManagerFactory("demo")` |
| JPA 3.2 in code | `new HibernatePersistenceConfiguration("demo").jdbcUrl(...)` ([10_orm.md](10_orm.md) section 18) |
| Spring Boot | `spring.datasource.url=...`, `spring.jpa.show-sql=true` in `application.properties` |

Don't commit real passwords in config files. Use environment variables or a secrets store in real projects.

---

## 5. Architecture: Configuration → SessionFactory → Session → Transaction

```
hibernate.cfg.xml + @Entity classes
            │
            ▼
   Configuration          reads settings, registers entity classes
            │ buildSessionFactory()       (slow: reads metadata, connects, builds SQL templates)
            ▼
   SessionFactory         ONE per database per application; thread-safe; heavy; create at startup
            │ openSession()               (cheap)
            ▼
   Session                one per unit of work (request/task); NOT thread-safe; light;
            │             holds the persistence context (first-level cache)
            │ beginTransaction()
            ▼
   Transaction            commit() / rollback()
            │
            ▼
   JDBC Connection ──► PostgreSQL
```

| Interface / class | Package | JPA equivalent | Notes |
|---|---|---|---|
| `Configuration` | `org.hibernate.cfg` | `Persistence` / `PersistenceConfiguration` | `configure()`, `addAnnotatedClass()`, `setProperty()`, `buildSessionFactory()` |
| `SessionFactory` | `org.hibernate` | `EntityManagerFactory` (it **extends** it) | `openSession()`, `getCurrentSession()`, `getCache()`, `getStatistics()`, `close()` |
| `Session` | `org.hibernate` | `EntityManager` (it **extends** it) | `persist`, `find`, `merge`, `remove`, `createQuery`, `beginTransaction`, `close` |
| `Transaction` | `org.hibernate` | `EntityTransaction` (it **extends** it) | `commit()`, `rollback()`, `isActive()` |

Because `Session` extends `EntityManager`, every JPA method works on a Hibernate session too.

C++ comparison: `SessionFactory` is like a global, expensive-to-build object created once in `main` (a connection pool + precomputed tables); a `Session` is a cheap local object created per task and destroyed after it.

### From long form to method chaining

Demo_03 (one statement per line):

```java
Configuration config = new Configuration();
config.addAnnotatedClass(com.telusko.Alien.class);
config.configure();
SessionFactory factory = config.buildSessionFactory();
Session session = factory.openSession();
```

Demo_04 (same thing chained, because every `Configuration` method returns the `Configuration` itself):

```java
SessionFactory factory = new Configuration()
        .addAnnotatedClass(com.telusko.Alien.class)
        .configure()
        .buildSessionFactory();
Session session = factory.openSession();
```

And the modern way to close things: `Session` and `SessionFactory` are `AutoCloseable`, so **try-with-resources** (Core Java part) closes them even if an exception happens:

```java
try (Session session = factory.openSession()) {
    Transaction t = session.beginTransaction();
    session.persist(a1);
    t.commit();
}   // session.close() called automatically
```

---

## 6. Saving data (Demo_03)

```java
@Entity                     // jakarta.persistence.Entity: "store objects of this class"
public class Alien {
    @Id                     // jakarta.persistence.Id: primary key
    private int aid;
    private String aname;
    private String tech;
    // getters, setters, toString
}
```

```java
Alien a1 = new Alien();
a1.setAid(102);
a1.setAname("Harsh");
a1.setTech("Spring");

Configuration config = new Configuration();
config.addAnnotatedClass(com.telusko.Alien.class);   // tell Hibernate about the entity
config.configure();
SessionFactory factory = config.buildSessionFactory();
Session session = factory.openSession();

Transaction transaction = session.beginTransaction();  // writes need a transaction
session.persist(a1);
transaction.commit();                                  // INSERT is sent and committed
session.close();
factory.close();
```

Real output and table:

```
Hibernate: create table Alien (aid integer not null, aname varchar(255), tech varchar(255), primary key (aid))
Hibernate: insert into Alien (aname,tech,aid) values (?,?,?)
```
```
telusko=# \d alien
 Column |          Type          | Nullable
--------+------------------------+----------
 aid    | integer                | not null
 aname  | character varying(255) |
 tech   | character varying(255) |
Indexes: "alien_pkey" PRIMARY KEY, btree (aid)
```

(PostgreSQL turns the unquoted name `Alien` into lowercase `alien`.)

### What each piece is for: tested by removing one at a time

| Removed | Real result |
|---|---|
| `@Entity` / `addAnnotatedClass` (Demo_02) | `Unable to locate persister: com.telusko.Alien` |
| `addAnnotatedClass` only (class has `@Entity`) | Same error: annotation alone isn't enough with native `Configuration`; the class must be registered (or listed with `<mapping class>`) |
| `hibernate.hbm2ddl.auto` | `insert into Alien ...` → `ERROR: relation "alien" does not exist` (nobody created the table) |
| `beginTransaction()` / `commit()` | Table created, **no INSERT, no error**: `select * from alien` → `(0 rows)`. Hibernate queued the insert but nothing flushed or committed it. Silent bug! |
| Run the same `persist(102)` twice | `ERROR: duplicate key value violates unique constraint "alien_pkey"` |

The `ConstraintViolationException` for the duplicate shows that Hibernate wraps the JDBC `SQLException` (SQLState 23505) into its own unchecked exception. No `throws SQLException` everywhere like in JDBC.

After inserting 101 Navin, 102 Harsh and 103 Kiran:

```
 aid | aname |  tech
-----+-------+--------
 101 | Navin | Java
 102 | Harsh | Spring
 103 | Kiran | Python
```

---

## 7. `hbm2ddl.auto`: who creates the tables

| Value | At startup | At shutdown | Use |
|---|---|---|---|
| `none` / not set | nothing | nothing | Production; tables must already exist |
| `validate` | checks tables match entities; fails if not | nothing | Production safety check |
| `update` | creates missing tables/columns; **never drops** or changes existing columns | nothing | Development (lecturer's choice) |
| `create` | drops and re-creates all tables (**data lost**) | nothing | Tests |
| `create-drop` | drop + create | drops the tables | Demos/tests (extra project here) |

Observed with `update`: the first run printed `create table Alien ...`; later runs printed only the INSERT (table already there). When Demo_05 changed the table name to `alien_data`, `update` created the new table and left the old `alien` table alone: `\dt` listed both.

Spring Boot's name for this setting: `spring.jpa.hibernate.ddl-auto`. Production projects use migration tools (Flyway, Liquibase) instead.

---

## 8. Seeing the SQL

- `hibernate.show_sql=true` → prints `Hibernate: insert into Alien (aname,tech,aid) values (?,?,?)`. The `?` are JDBC parameters (Hibernate uses `PreparedStatement`, so it's safe from SQL injection).
- `hibernate.format_sql=true` → multi-line SQL.
- To see the parameter **values** too, turn on logging for `org.hibernate.orm.jdbc.bind` at TRACE level (Spring Boot: `logging.level.org.hibernate.orm.jdbc.bind=trace`).
- Keep `show_sql` on while learning. It's the only way to notice extra queries (N+1, eager loading).

---

## 9. Fetching data (Demo_04)

The lecturer's Demo_04 `Main` keeps every variant as comments:

```java
SessionFactory factory = new Configuration().addAnnotatedClass(com.telusko.Alien.class).configure().buildSessionFactory();
Session session = factory.openSession();

//        Alien a1 = session.find(Alien.class, 103);
//        Alien a1 = session.byId(Alien.class).load(103);

//        Lazy Fetching
//        Alien a1 = session.byId(Alien.class).getReference(103);

//       Eager Fetching- firing the select query
//        Alien a1 = session.get(Alien.class, 103);

//        Eager Fetching- find method also uses eager fetching technique
//        Alien a1 = session.find(Alien.class, 103);
```

Reading does **not** need a transaction. I ran each one with `println` markers to see **when** the SELECT happens (Hibernate 7.0.0.Beta3, the lecturer's version):

```
>> step find
Hibernate: select a1_0.aid,a1_0.aname,a1_0.tech from Alien a1_0 where a1_0.aid=?
>> after find
Alien{aid=103, aname='Kiran', tech='Python'}
>> second find, same object? true                        ← no 2nd SELECT: first-level cache

>> step get
Hibernate: select a1_0.aid,a1_0.aname,a1_0.tech from Alien a1_0 where a1_0.aid=?
>> after get

>> step load                                             ← session.byId(Alien.class).load(103)
Hibernate: select a1_0.aid,a1_0.aname,a1_0.tech from Alien a1_0 where a1_0.aid=?
>> after byId().load

>> step ref                                              ← session.byId(Alien.class).getReference(103)
>> after getReference, class = Alien$HibernateProxy$fwjGzzMA     ← no SELECT yet, a proxy
>> id without query: 103                                 ← the proxy already knows the id
>> now touching a field
Hibernate: select a1_0.aid,a1_0.aname,a1_0.tech from Alien a1_0 where a1_0.aid=?
Kiran
```

| Method | When it hits the DB | Missing id (999) | Returns |
|---|---|---|---|
| `session.find(Alien.class, id)` (JPA, **recommended**) | Immediately (eager) | `null` | real object |
| `session.get(Alien.class, id)` (Hibernate, **deprecated** in 7) | Immediately | `null` | real object |
| `session.byId(Alien.class).load(id)` (deprecated in 7.4) | Immediately | `null` | real object |
| `session.getReference(Alien.class, id)` / `byId(...).getReference(id)` | **Later**, on first access to a non-id field (lazy) | Proxy returned; exception on access | **proxy** subclass |

Missing id, real output:

```
>> find(999) = null
>> get(999)  = null
>> getReference(999) returned an object, touching it...
Hibernate: select ... where a1_0.aid=?
>> EXCEPTION org.hibernate.ObjectNotFoundException: No row with the given identifier exists: [com.telusko.Alien#999]
```

- **Proxy**: Hibernate generates (with Byte Buddy) a subclass of `Alien` at runtime whose methods load the real data the first time they're called. That's why entity classes must not be `final`.
- **When is `getReference` useful?** When you only need the object to point to it, e.g. `laptop.setAlien(session.getReference(Alien.class, 101))` sets a foreign key without a SELECT.
- Old Hibernate had `session.load(Class, id)` for this (it returned a proxy). It's **removed** in Hibernate 7; the remaining `load(Object, Object)` is a different method that fills an existing object.

---

## 10. Updating data (Demo_04)

```java
//        updating the existing data
Alien a1 = new Alien();
a1.setAid(102);
a1.setAname("Harsh");
a1.setTech("Cloud");

Transaction transaction = session.beginTransaction();
session.merge(a1);
transaction.commit();
```

Real output:

```
Hibernate: select a1_0.aid,a1_0.aname,a1_0.tech from Alien a1_0 where a1_0.aid=?
>> merge returned same object? false
Hibernate: update Alien set aname=?,tech=? where aid=?
```

`merge` = "make the database look like this object":
1. SELECT the row with that id (into the session).
2. Copy the values from your object onto the managed copy.
3. At commit, dirty checking sends the UPDATE.

`merge` **returns the managed copy** (`managed != a1`). Keep using the returned object, not the one you passed in.

If the id **doesn't exist**, `merge` **inserts** (tested with 104 Avni):

```
Hibernate: select a1_0.aid,a1_0.aname,a1_0.tech from Alien a1_0 where a1_0.aid=?
Hibernate: insert into Alien (aname,tech,aid) values (?,?,?)
```

Other ways to update:

| Way | Code |
|---|---|
| Load, change, commit (dirty checking, no update call) | `Alien a = session.find(Alien.class, 102); a.setTech("Cloud"); tx.commit();` |
| `merge` a detached/new object | `session.merge(a1)` |
| HQL bulk update | `session.createMutationQuery("update Alien set tech='Cloud' where aid=102").executeUpdate()` (section 21) |
| Old `session.update(obj)` / `saveOrUpdate(obj)` | **Removed in Hibernate 7** (deprecated since 6.0) |

---

## 11. Deleting data (Demo_04)

```java
Transaction transaction = session.beginTransaction();
Alien a1 = session.find(Alien.class, 104);
session.remove(a1);
transaction.commit();
```

```
Hibernate: select a1_0.aid,a1_0.aname,a1_0.tech from Alien a1_0 where a1_0.aid=?
Hibernate: delete from Alien where aid=?
```

- `remove` needs a **managed** object, hence the `find` first. (Shortcut without SELECT: `session.remove(session.getReference(Alien.class, 104))`.)
- Running it again when 104 is already gone: `find` returns `null`, and `remove(null)` throws `IllegalArgumentException: attempt to create delete event with null entity`. Check for `null` first.
- Old `session.delete(obj)` is **removed in Hibernate 7**; use `remove`.

Final table after the Demo_04 steps:

```
 aid | aname |  tech
-----+-------+--------
 101 | Navin | Java
 102 | Harsh | Cloud
 103 | Kiran | Python
```

### CRUD summary (native Hibernate 7)

| CRUD | Method | Needs transaction |
|---|---|---|
| Create | `session.persist(obj)` | yes |
| Read | `session.find(Cls, id)`, `getReference`, HQL | no |
| Update | change a managed object, or `session.merge(obj)` | yes |
| Delete | `session.remove(managedObj)` | yes |

---

## 12. Hibernate 7 API changes (checked in the jars)

Many tutorials (and old projects) use methods that no longer exist. I listed `Session`'s methods by reflection in both the lecturer's 7.0.0.Beta3 and 7.4.18.Final:

| Old method | Status in Hibernate 7 | Use instead |
|---|---|---|
| `session.save(obj)` | **removed** | `persist(obj)` |
| `session.update(obj)` | **removed** | `merge(obj)` or dirty checking |
| `session.saveOrUpdate(obj)` | **removed** | `merge(obj)` |
| `session.delete(obj)` | **removed** | `remove(obj)` |
| `session.load(Class, id)` | **removed** | `getReference(Class, id)` |
| `session.get(Class, id)` | deprecated | `find(Class, id)` |
| `session.byId(Class)` | deprecated in 7.4 (fine in 7.0) | `find` / `getReference` |
| `session.createQuery(String)` (untyped) | deprecated | `createQuery(String, Class)` / `createSelectionQuery` / `createMutationQuery` |
| `session.createNativeQuery(String)` (untyped) | deprecated | `createNativeQuery(String, Class)` |

Rule of thumb: **use the JPA names** (`persist`, `find`, `merge`, `remove`, `getReference`); they work in Hibernate 5, 6 and 7 and in Spring Data JPA.

---

## 13. `@Table` and `@Column` (Demo_05)

By default the table name = entity class name, column name = field name. Change them:

```java
@Entity
@Table(name = "alien_data")
public class Alien {

    @Id
    @Column(name = "a_id")
    private int aid;
    @Column(name = "a_name")
    private String aname;
    private String tech;
    ...
}
```

Real output (with `update`, a new table next to the old one):

```
Hibernate: create table alien_data (a_id integer not null, a_name varchar(255), tech varchar(255), primary key (a_id))
Hibernate: insert into alien_data (a_name,tech,a_id) values (?,?,?)
```
```
 a_id | a_name |   tech
------+--------+-----------
  104 | Avni   | Databases
```

Three names to keep apart:

| Name | Default | Changed by | Used in |
|---|---|---|---|
| **Entity name** | class name `Alien` | `@Entity(name = "...")` | HQL/JPQL: `from Alien` |
| **Table name** | entity name | `@Table(name = "alien_data")` | SQL |
| **Column name** | field name | `@Column(name = "a_name")` | SQL |

So even with `@Table(name="alien_data")`, HQL still says `from Alien where aname = ...`. Hibernate translates to `alien_data`/`a_name`.

More `@Column` options: `nullable = false` (NOT NULL), `length = 50` (varchar(50)), `unique = true`, `precision`/`scale` (decimals), `columnDefinition = "text"`, `insertable/updatable = false`.

`@Transient` (`jakarta.persistence.Transient`, not Java's `transient` keyword, though that also works) keeps a field **out of** the table. See section 14.

---

## 14. Embeddable objects (`@Embeddable`, `@Embedded`)

A small class that has **no table of its own**; its fields become columns of the owner's table (solves the granularity mismatch from [10_orm.md](10_orm.md)).

```java
@Embeddable                       // no table of its own
public class Laptop {
    private String brand;
    private String model;
    private int ram;
    public Laptop() { }
    public Laptop(String brand, String model, int ram) { ... }
}

@Entity
public class Alien {
    @Id
    private int aid;
    private String aname;
    private String tech;

    @Transient                    // not saved
    private String password;

    @Embedded                     // optional: an @Embeddable type is embedded anyway
    private Laptop laptop;
}
```

```java
Alien a1 = new Alien(101, "Navin", "Java", new Laptop("Asus", "ROG", 16));
a1.setPassword("secret");
session.persist(a1);
```

Real output:

```
Hibernate: create table Alien (aid integer not null, ram integer, aname varchar(255), brand varchar(255), model varchar(255), tech varchar(255), primary key (aid))
Hibernate: insert into Alien (aname,brand,model,ram,tech,aid) values (?,?,?,?,?,?)
>> read back in a new session
Hibernate: select a1_0.aid,a1_0.aname,a1_0.brand,a1_0.model,a1_0.ram,a1_0.tech from Alien a1_0 where a1_0.aid=?
Alien{aid=101, aname='Navin', tech='Java', password=null, laptop=Laptop{brand='Asus', model='ROG', ram=16}}
```

- `brand`, `model`, `ram` are columns of `Alien`; there's no `laptop` table.
- `password` has no column and came back `null`.
- Use embeddables for value objects with no identity of their own: address, name (first/middle/last), money (amount + currency). Two embedded fields of the same type need `@AttributeOverride` to rename columns.
- Records can be embeddables since Jakarta Persistence 3.2.

If a laptop needs its own id, its own table, or can be shared, make it an **entity** and use a relationship (next section).

---

## 15. Relationships between entities

`Laptop` as a separate `@Entity` (lid, brand, model, ram). Each mapping below was run on PostgreSQL with `create-drop`; the DDL shows what tables you get.

### 15.1 One-to-one: `@OneToOne`

```java
@Entity
public class Alien {
    @Id private int aid;
    private String aname;
    private String tech;

    @OneToOne                     // alien table gets a foreign key column laptop_lid
    private Laptop laptop;
}
```

```java
Laptop l1 = new Laptop(1, "Asus", "ROG", 16);
Alien a1 = new Alien(101, "Navin", "Java", l1);
session.persist(l1);          // no cascade: the laptop must be saved too
session.persist(a1);
```

```
Hibernate: create table Alien (aid integer not null, laptop_lid integer unique, aname varchar(255), tech varchar(255), primary key (aid))
Hibernate: create table Laptop (lid integer not null, ram integer not null, brand varchar(255), model varchar(255), primary key (lid))
Hibernate: alter table if exists Alien add constraint FKbi5qvtlytmkcbw75r20numuvd foreign key (laptop_lid) references Laptop
Hibernate: insert into Laptop (brand,model,ram,lid) values (?,?,?,?)
Hibernate: insert into Alien (aname,laptop_lid,tech,aid) values (?,?,?,?)
>> find alien (OneToOne is EAGER by default)
Hibernate: select a1_0.aid,a1_0.aname,l1_0.lid,l1_0.brand,l1_0.model,l1_0.ram,a1_0.tech from Alien a1_0 left join Laptop l1_0 on l1_0.lid=a1_0.laptop_lid where a1_0.aid=?
Alien{aid=101, aname='Navin', tech='Java', laptop=Laptop{lid=1, brand='Asus', model='ROG', ram=16}}
```

Foreign key column name = field name + `_` + the other entity's id column (`laptop_lid`); `unique` makes it truly one-to-one. Change it with `@JoinColumn(name = "laptop_id")`.

### 15.2 One-to-many **without** `mappedBy`: Hibernate makes a join table

```java
@OneToMany                    // no mappedBy
private List<Laptop> laptops;
```

```
Hibernate: create table Alien (aid integer not null, aname varchar(255), tech varchar(255), primary key (aid))
Hibernate: create table Alien_Laptop (Alien_aid integer not null, laptops_lid integer not null unique)
Hibernate: create table Laptop (lid integer not null, ram integer not null, brand varchar(255), model varchar(255), primary key (lid))
...
Hibernate: insert into Alien (aname,tech,aid) values (?,?,?)
Hibernate: insert into Alien_Laptop (Alien_aid,laptops_lid) values (?,?)
Hibernate: insert into Alien_Laptop (Alien_aid,laptops_lid) values (?,?)
```

It works, but a one-to-many doesn't need a third table: a foreign key in `Laptop` is enough. That's what `mappedBy` gives.

### 15.3 One-to-many / many-to-one, bidirectional with `mappedBy` (the usual way)

```java
@Entity
public class Laptop {
    @Id private int lid;
    private String brand;
    private String model;
    private int ram;

    @ManyToOne                    // owning side: laptop table has the foreign key alien_aid
    private Alien alien;
}

@Entity
public class Alien {
    @Id private int aid;
    private String aname;
    private String tech;

    @OneToMany(mappedBy = "alien")   // the "alien" field in Laptop owns the relationship
    private List<Laptop> laptops = new ArrayList<>();

    public void addLaptop(Laptop l) { laptops.add(l); l.setAlien(this); }   // keep both sides in sync
}
```

```java
Alien a1 = new Alien(101, "Navin", "Java");
Laptop l1 = new Laptop(1, "Asus", "ROG", 16);
Laptop l2 = new Laptop(2, "Dell", "XPS", 32);
a1.addLaptop(l1);
a1.addLaptop(l2);
session.persist(a1);
session.persist(l1);
session.persist(l2);
```

```
Hibernate: create table Alien (aid integer not null, aname varchar(255), tech varchar(255), primary key (aid))
Hibernate: create table Laptop (alien_aid integer, lid integer not null, ram integer not null, brand varchar(255), model varchar(255), primary key (lid))
Hibernate: alter table if exists Laptop add constraint FKj6fujf20hlyuexsew024qms27 foreign key (alien_aid) references Alien
Hibernate: insert into Alien (aname,tech,aid) values (?,?,?)
Hibernate: insert into Laptop (alien_aid,brand,model,ram,lid) values (?,?,?,?,?)
Hibernate: insert into Laptop (alien_aid,brand,model,ram,lid) values (?,?,?,?,?)
```

Two tables, one foreign key. Rules:
- The **owning side** is the one with the foreign key (`@ManyToOne` in `Laptop`). Hibernate only looks at the owning side when writing. If you only did `a1.getLaptops().add(l1)` without `l1.setAlien(a1)`, `alien_aid` would be saved as `null`. That's why `addLaptop` sets both sides.
- `mappedBy = "alien"` names the **field** in `Laptop`, not a column.
- Without `mappedBy` on a bidirectional pair you'd get both a join table and a foreign key.
- `cascade = CascadeType.ALL` on `@OneToMany` would let `persist(a1)` save the laptops too (see [10_orm.md](10_orm.md) section 10).

### 15.4 Many-to-many: `@ManyToMany` + join table

```java
@Entity
public class Alien {
    @Id private int aid;
    private String aname;

    @ManyToMany                   // owning side: join table Alien_Laptop
    private List<Laptop> laptops = new ArrayList<>();

    public void addLaptop(Laptop l) { laptops.add(l); l.getAliens().add(this); }
}

@Entity
public class Laptop {
    @Id private int lid;
    private String brand;

    @ManyToMany(mappedBy = "laptops")
    private List<Alien> aliens = new ArrayList<>();
}
```

```java
navin.addLaptop(asus);
navin.addLaptop(dell);
harsh.addLaptop(dell);            // Dell is shared by two aliens
```

```
Hibernate: create table Alien (aid integer not null, aname varchar(255), primary key (aid))
Hibernate: create table Alien_Laptop (aliens_aid integer not null, laptops_lid integer not null)
Hibernate: create table Laptop (lid integer not null, brand varchar(255), primary key (lid))
...
Hibernate: insert into Alien_Laptop (aliens_aid,laptops_lid) values (?,?)      ← 3 rows: Navin-Asus, Navin-Dell, Harsh-Dell
>> who uses the Dell?
Hibernate: select l1_0.lid,l1_0.brand from Laptop l1_0 where l1_0.lid=?
Hibernate: select a1_0.laptops_lid,a1_1.aid,a1_1.aname from Alien_Laptop a1_0 join Alien a1_1 on a1_1.aid=a1_0.aliens_aid where a1_0.laptops_lid=?
[Alien{aid=101, aname='Navin'}, Alien{aid=102, aname='Harsh'}]
```

Rename the join table and columns with `@JoinTable(name = "alien_laptop", joinColumns = @JoinColumn(name = "alien_id"), inverseJoinColumns = @JoinColumn(name = "laptop_id"))`. If the link needs its own data (e.g. "since date"), make the join table a separate entity with two `@ManyToOne`s.

| Mapping | Tables | Foreign key lives in |
|---|---|---|
| `@OneToOne` | 2 | owner (`alien.laptop_lid`, unique) |
| `@OneToMany` alone | 3 (join table) | join table |
| `@OneToMany(mappedBy)` + `@ManyToOne` | 2 | the "many" side (`laptop.alien_aid`) |
| `@ManyToMany` (+ `mappedBy` on the other side) | 3 | join table |

---

## 16. Fetch types: LAZY vs EAGER

Defaults (JPA):

| Annotation | Default |
|---|---|
| `@OneToOne`, `@ManyToOne` | `FetchType.EAGER` |
| `@OneToMany`, `@ManyToMany` | `FetchType.LAZY` |

**LAZY collection** (section 15.3 mapping, default), real output:

```
>> find alien
Hibernate: select a1_0.aid,a1_0.aname,a1_0.tech from Alien a1_0 where a1_0.aid=?            ← only Alien
>> print alien
Alien{aid=101, aname='Navin', tech='Java'}
>> touch a.getLaptops()
Hibernate: select l1_0.alien_aid,l1_0.lid,l1_0.brand,l1_0.model,l1_0.ram from Laptop l1_0 where l1_0.alien_aid=?   ← now
[Laptop{lid=1, brand='Asus', model='ROG', ram=16}, Laptop{lid=2, brand='Dell', model='XPS', ram=32}]
>> find laptop (ManyToOne is EAGER by default)
Hibernate: select l1_0.lid,a1_0.aid,a1_0.aname,a1_0.tech,l1_0.brand,l1_0.model,l1_0.ram from Laptop l1_0 left join Alien a1_0 on a1_0.aid=l1_0.alien_aid where l1_0.lid=?
Laptop{lid=2, brand='Dell', model='XPS', ram=32} belongs to Navin
>> touch laptops after the session is closed
org.hibernate.LazyInitializationException: Cannot lazily initialize collection of role 'com.telusko.o2m.Alien.laptops' with key '101' (no session)
```

**EAGER collection**: `@OneToMany(mappedBy = "alien", fetch = FetchType.EAGER)`:

```
>> find alien
Hibernate: select a1_0.aid,a1_0.aname,a1_0.tech,l1_0.alien_aid,l1_0.lid,l1_0.brand,l1_0.model,l1_0.ram from Alien a1_0 left join Laptop l1_0 on a1_0.aid=l1_0.alien_aid where a1_0.aid=?
>> touch a.getLaptops()
[Laptop{lid=1, ...}, Laptop{lid=2, ...}]                         ← no new query
>> find laptop (ManyToOne is EAGER by default)
Hibernate: select l1_0.lid,a1_0.aid,... from Laptop l1_0 left join Alien a1_0 on ... where l1_0.lid=?
Hibernate: select l1_0.alien_aid,l1_0.lid,... from Laptop l1_0 where l1_0.alien_aid=?   ← extra: the alien's EAGER laptops
>> touch laptops after the session is closed
[Laptop{lid=1, ...}, Laptop{lid=2, ...}]                         ← works, already loaded
```

| | LAZY | EAGER |
|---|---|---|
| When related data loads | On first access | Together with the owner (join or extra select) |
| Unused data | Not loaded (fast) | Always loaded, even if not needed |
| After session closed | `LazyInitializationException` | Works |
| Risk | N+1 queries in loops | Loading huge object graphs; chains of extra queries (as with `find laptop` above) |

Advice: keep collections LAZY, consider `@ManyToOne(fetch = FetchType.LAZY)` too, and load what a use case needs with `join fetch` in HQL ([10_orm.md](10_orm.md) section 15).

The lecturer's Demo_04 comments use "lazy" and "eager" for `getReference` vs `find`/`get` (section 9): same idea, applied to one object instead of a relationship.

---

## 17. Entity lifecycle in practice

States (diagram in [10_orm.md](10_orm.md) section 11): **transient → persistent (managed) → detached / removed**. Real runs (Hibernate 7.4.18):

**1. Change after `persist`, before commit**

```java
Alien a = new Alien(101, "Navin", "Java");   // transient
s.persist(a);                                 // persistent
System.out.println("contains after persist? " + s.contains(a));
a.setTech("Blockchain");                      // change while managed
t.commit();
```
```
contains after persist? true
Hibernate: insert into Alien (aname,tech,aid) values (?,?,?)
Hibernate: update Alien set aname=?,tech=? where aid=?
in DB: Alien{aid=101, aname='Navin', tech='Blockchain'}
```

The INSERT uses the values at `persist` time; dirty checking then adds an UPDATE.

**2. Detached objects are not tracked**

```java
try (Session s = factory.openSession()) { detached = s.find(Alien.class, 101); }   // closed → detached
detached.setTech("AI");
```
```
in DB: Alien{aid=101, aname='Navin', tech='Blockchain'}      ← change ignored
```

**3. `merge` re-attaches the state**

```
Hibernate: select ... where a1_0.aid=?
merge returns the managed copy, same object? false
Hibernate: update Alien set aname=?,tech=? where aid=?
in DB: Alien{aid=101, aname='Navin', tech='AI'}
```

**4. `evict`, `refresh`, `clear`**

```java
Alien a = s.find(Alien.class, 101);
s.evict(a);                                  // detach one object
System.out.println("contains after evict? " + s.contains(a));
Alien b = s.find(Alien.class, 101);          // SELECT again (not in the cache any more)
b.setTech("changed in memory");
s.refresh(b);                                // reload from DB, undo the change
s.clear();                                   // detach everything
```
```
contains after evict? false
Hibernate: select ...                        ← find after evict
Hibernate: select ...                        ← refresh
after refresh: Alien{aid=101, aname='Navin', tech='AI'}
contains after clear? false
```

**5. `persist` on a detached object**

```
Hibernate: insert into Alien (aname,tech,aid) values (?,?,?)
org.hibernate.exception.ConstraintViolationException: could not execute statement [ERROR: duplicate key value violates unique constraint "alien_pkey" ...
```

With an id you assign yourself (and no `@Version`), Hibernate can't tell "detached" from "new", so it tries an INSERT. Use `merge` for objects that may already exist.

**6. `rollback`**

```java
s.persist(new Alien(102, "Harsh", "Spring"));
s.flush();                                   // INSERT sent to the DB, not committed
t.rollback();
```
```
Hibernate: insert into Alien (aname,tech,aid) values (?,?,?)
102 after rollback: null
```

`flush()` sends SQL; only `commit()` makes it permanent. Typical pattern:

```java
Transaction t = null;
try (Session s = factory.openSession()) {
    t = s.beginTransaction();
    // work
    t.commit();
} catch (RuntimeException e) {
    if (t != null && t.isActive()) t.rollback();
    throw e;
}
```

(Spring's `@Transactional` writes this for you later.)

| Method | Effect |
|---|---|
| `persist(o)` | transient → managed (INSERT at flush) |
| `find` / `getReference` / query | load as managed |
| `merge(o)` | copy state of a detached/new object into a managed one; returns it |
| `remove(o)` | managed → removed (DELETE at flush) |
| `evict(o)` / `detach(o)` | managed → detached |
| `clear()` | detach everything in the session |
| `refresh(o)` | reload from DB, overwriting in-memory changes |
| `flush()` | send pending SQL now (still inside the transaction) |
| `contains(o)` | is it managed by this session? |
| `close()` | session gone; all its objects detached |

---

## 18. Caching: first level and second level

### 18.1 First-level cache (always on)

The **session's persistence context**: inside one session, `find` for the same id runs SQL only once and returns the same object (section 9: `second find, same object? true`). It belongs to one session and disappears when the session closes, so a **second session** runs the SELECT again.

### 18.2 Second-level cache (optional, shared by all sessions)

Lives in the **`SessionFactory`**, so every session can use it. Hibernate doesn't store the data itself; it uses a cache provider through the **JCache** standard (JSR 107): Caffeine, Ehcache 3, Infinispan, Hazelcast…

Dependencies used here:

```xml
<dependency>
    <groupId>org.hibernate.orm</groupId>
    <artifactId>hibernate-jcache</artifactId>          <!-- Hibernate ↔ JCache bridge -->
    <version>7.4.18.Final</version>
</dependency>
<dependency>
    <groupId>com.github.ben-manes.caffeine</groupId>
    <artifactId>jcache</artifactId>                    <!-- Caffeine as the JCache provider -->
    <version>3.3.1</version>
</dependency>
```

> I first tried `org.ehcache:ehcache:3.12.0:jakarta` (the provider most tutorials show). The build failed: it pulls an old JAXB/FastInfoset dependency whose POM points at the dead `maven.java.net` repository (`certificate_expired`). Caffeine's JCache worked with no extra setup. If you need Ehcache, exclude its `org.glassfish.jaxb` dependencies.

Settings (in `hibernate.cfg.xml` or with `setProperty`):

```xml
<property name="hibernate.cache.use_second_level_cache">true</property>
<property name="hibernate.cache.region.factory_class">jcache</property>
<property name="hibernate.javax.cache.provider">com.github.benmanes.caffeine.jcache.spi.CaffeineCachingProvider</property>
<property name="hibernate.javax.cache.missing_cache_strategy">create</property>
<property name="hibernate.generate_statistics">true</property>    <!-- to count hits -->
```

Mark the entity as cacheable:

```java
@Entity
@Cacheable                                              // jakarta.persistence: may be cached
@Cache(usage = CacheConcurrencyStrategy.READ_WRITE)     // org.hibernate.annotations: how to keep it consistent
public class Alien { ... }
```

Test: save Alien 101, empty the cache (`factory.getCache().evictAllRegions()`), then `find` twice in session 1 and once in session 2:

```java
try (Session s1 = factory.openSession()) {
    System.out.println(s1.find(Alien.class, 101));
    System.out.println(s1.find(Alien.class, 101));       // first-level cache
}
try (Session s2 = factory.openSession()) {
    System.out.println(s2.find(Alien.class, 101));       // L1 is gone; L2 may answer
}
```

| Second-level cache OFF | Second-level cache ON |
|---|---|
| `>> session 1: find twice`<br>`Hibernate: select ... where a1_0.aid=?`<br>`Alien{aid=101, ...}`<br>`Alien{aid=101, ...}`<br>`>> session 2: find again`<br>`Hibernate: select ... where a1_0.aid=?`<br>`Alien{aid=101, ...}` | `>> session 1: find twice`<br>`Hibernate: select ... where a1_0.aid=?`<br>`Alien{aid=101, ...}`<br>`Alien{aid=101, ...}`<br>`>> session 2: find again`<br>`Alien{aid=101, ...}`  ← **no SELECT** |
| `L2 hits=0, misses=0, puts=0, JDBC statements=3` | `L2 hits=1, misses=1, puts=2, JDBC statements=2` |

(JDBC statements include the INSERT. Puts=2: one when the row was inserted, one after the SELECT.)

Two surprises from testing:
- With `hibernate-jcache` on the classpath, my first run **without** `use_second_level_cache` already used the cache (no SELECT at all, plus warning `HHH90001006: Missing cache region [com.telusko.cache.Alien] was created with provider-specific default policies`). Hibernate turns L2 on automatically when it finds a region factory. Set the property explicitly to be sure.
- A `READ_WRITE` cache stores the entity at **insert** time, so even the first `find` was served from the cache until I emptied it.

| Concurrency strategy | Use for |
|---|---|
| `READ_ONLY` | Data that never changes (countries, categories); fastest; updates throw |
| `NONSTRICT_READ_WRITE` | Rarely updated; a short window of stale data is OK |
| `READ_WRITE` | Normal read/write data; uses soft locks to stay consistent |
| `TRANSACTIONAL` | With a JTA transactional cache |

- **Query cache** (`hibernate.cache.use_query_cache=true` + `query.setCacheable(true)`) caches query **results** (lists of ids).
- Caches only help if data is read much more than written; with several app servers, use a distributed cache or none.

| | First-level | Second-level |
|---|---|---|
| Scope | One `Session` | `SessionFactory` (all sessions) |
| On by default | Yes, can't be turned off | No (needs provider + config; see surprise above) |
| Configured with | nothing | properties + `@Cacheable`/`@Cache` |
| Cleared by | `close()`, `clear()`, `evict()` | `factory.getCache().evict...()`, expiry policies |

---

## 19. Primary key generation

Until now the lecturer sets ids by hand (`a1.setAid(101)`). To let the database/Hibernate generate them:

```java
@Entity
public class Laptop {
    @Id
    @GeneratedValue                // AUTO: on PostgreSQL Hibernate uses a sequence
    private int lid;
    ...
}
```

Real output (PostgreSQL):

```
Hibernate: create sequence Laptop_SEQ start with 1 increment by 50
Hibernate: create table Laptop (lid integer not null, price integer not null, ram integer not null, brand varchar(255), model varchar(255), primary key (lid))
Hibernate: select nextval('Laptop_SEQ')
Hibernate: select nextval('Laptop_SEQ')
Hibernate: insert into Laptop (brand,model,price,ram,lid) values (?,?,?,?,?)
... (6 inserts)
```

Six inserts but only **two** `nextval` calls: `increment by 50` lets Hibernate reserve a block of ids in memory (the **pooled optimizer**), so it doesn't ask the database for every row. The ids came out 1–6.

| Strategy | PostgreSQL SQL | Notes |
|---|---|---|
| `AUTO` (default) | sequence `<Entity>_SEQ`, increment 50 | Hibernate 6+ default |
| `SEQUENCE` | same, customise with `@SequenceGenerator(name, sequenceName, allocationSize)` | Best for PostgreSQL/Oracle |
| `IDENTITY` | `generated by default as identity` | MySQL style; INSERT runs immediately at `persist`, no batching ([10_orm.md](10_orm.md) section 9) |
| `TABLE` | separate counter table | Slow, portable |
| `UUID` | `uuid` column | `@GeneratedValue(strategy = GenerationType.UUID) private UUID id;` |

Use a wrapper (`Integer`/`Long`) for generated ids if you want "not saved yet" to be `null` instead of `0`.

---

## 20. Querying: the options

| Way | Language | Example |
|---|---|---|
| `find` | — | `session.find(Laptop.class, 1)` |
| **HQL** (Hibernate Query Language) / JPQL | object queries: **entity and field names** | `from Laptop where ram > 8` |
| Criteria API | Java method calls, built at runtime | `cb.gt(root.get("ram"), 8)` |
| Native SQL | real SQL: **table and column names** | `select * from Laptop where ram >= ?1` |
| Named query | HQL declared once on the entity | `@NamedQuery(name = "Laptop.byBrand", query = "...")` |

HQL vs SQL:

| HQL | SQL |
|---|---|
| `from Laptop` | `select * from laptop` |
| Uses class `Laptop`, field `ram` (case-sensitive) | Uses table `laptop`, column `ram` |
| Same query works on every database (dialect translates) | Database-specific syntax possible |
| Returns entity objects | Returns rows (Hibernate can map them) |
| `select` part optional | `select` required |

---

## 21. HQL examples (all tested)

Test data: 6 laptops (Asus ROG 16/120000, Dell XPS 32/150000, Apple MacBook Air 8/99000, Asus Vivobook 8/45000, Lenovo ThinkPad 16/80000, Dell Inspiron 8/50000).

**1. Filter**

```java
List<Laptop> big = s.createQuery("from Laptop where ram > 8", Laptop.class).getResultList();
```
```
Hibernate: select l1_0.lid,l1_0.brand,l1_0.model,l1_0.price,l1_0.ram from Laptop l1_0 where l1_0.ram>8
Laptop{lid=1, Asus ROG, ram=16, price=120000}
Laptop{lid=2, Dell XPS, ram=32, price=150000}
Laptop{lid=5, Lenovo ThinkPad, ram=16, price=80000}
```

**2. Named parameter + alias + order**

```java
s.createQuery("from Laptop l where l.brand = :brand order by l.price", Laptop.class)
 .setParameter("brand", "Asus").getResultList();
```
```
Hibernate: select ... from Laptop l1_0 where l1_0.brand=? order by l1_0.price
Laptop{lid=4, Asus Vivobook, ram=8, price=45000}
Laptop{lid=1, Asus ROG, ram=16, price=120000}
```

Never build HQL with `+` and user input (`"... where brand = '" + input + "'"`): that's HQL/SQL injection. Use parameters (`:name` or positional `?1`).

**3. Projection (some fields) → `Object[]`**

```java
List<Object[]> rows = s.createQuery("select brand, model from Laptop where price < 60000", Object[].class).getResultList();
rows.forEach(r -> System.out.println(Arrays.toString(r)));
```
```
Hibernate: select l1_0.brand,l1_0.model from Laptop l1_0 where l1_0.price<60000
[Asus, Vivobook]
[Dell, Inspiron]
```

**4. Projection into a record + limit**

```java
public record BrandPrice(String brand, int price) { }

s.createQuery("select brand, price from Laptop order by price desc", BrandPrice.class)
 .setMaxResults(2).getResultList();
```
```
Hibernate: select l1_0.brand,l1_0.price from Laptop l1_0 order by l1_0.price desc fetch first ? rows only
BrandPrice[brand=Dell, price=150000]
BrandPrice[brand=Asus, price=120000]
```

(Hibernate 6+ maps the selected columns straight into the record's constructor; the JPA-standard form is `select new com.telusko.hql.BrandPrice(brand, price) from Laptop`.)

**5. Aggregates + group by**

```java
s.createQuery("select brand, count(*), avg(price) from Laptop group by brand order by brand", Object[].class)
```
```
Hibernate: select l1_0.brand,count(*),avg(l1_0.price) from Laptop l1_0 group by l1_0.brand order by l1_0.brand
[Apple, 1, 99000.0]
[Asus, 2, 82500.0]
[Dell, 2, 100000.0]
[Lenovo, 1, 80000.0]
```

**6. Single value**

```java
Long count = s.createQuery("select count(*) from Laptop", Long.class).getSingleResult();   // count = 6
```

`getSingleResult()` throws `NoResultException` for 0 rows and `NonUniqueResultException` for more than 1. Hibernate also has `uniqueResult()` / `getSingleResultOrNull()`.

**7. Pagination**

```java
s.createQuery("from Laptop order by lid", Laptop.class).setFirstResult(2).setMaxResults(2).getResultList();
```
```
Hibernate: select ... from Laptop l1_0 order by l1_0.lid offset ? rows fetch first ? rows only
Laptop{lid=3, Apple MacBook Air, ram=8, price=99000}
Laptop{lid=4, Asus Vivobook, ram=8, price=45000}
```

Page `p` (0-based) of size `n`: `setFirstResult(p * n).setMaxResults(n)`. The dialect picked `offset ... fetch first` (PostgreSQL also accepts `limit/offset`).

**8. Named query**

```java
@Entity
@NamedQuery(name = "Laptop.byBrand", query = "from Laptop where brand = :brand")
public class Laptop { ... }

s.createNamedQuery("Laptop.byBrand", Laptop.class).setParameter("brand", "Dell").getResultList();
```
```
[Laptop{lid=2, Dell XPS, ram=32, price=150000}, Laptop{lid=6, Dell Inspiron, ram=8, price=50000}]
```

Named queries are checked when the `SessionFactory` starts, so a typo fails at startup instead of at runtime.

**9. Criteria API** (queries built in Java code, useful when filters are optional)

```java
CriteriaBuilder cb = s.getCriteriaBuilder();
CriteriaQuery<Laptop> cq = cb.createQuery(Laptop.class);
Root<Laptop> root = cq.from(Laptop.class);
cq.select(root).where(cb.and(cb.equal(root.get("ram"), 8), cb.lt(root.get("price"), 60000)));
s.createQuery(cq).getResultList();
```
```
Hibernate: select ... from Laptop l1_0 where l1_0.ram=? and l1_0.price<?
Laptop{lid=4, Asus Vivobook, ram=8, price=45000}
Laptop{lid=6, Dell Inspiron, ram=8, price=50000}
```

**10. Native SQL**

```java
s.createNativeQuery("select * from Laptop where ram >= ?1", Laptop.class).setParameter(1, 32).getResultList();
```
```
Hibernate: select * from Laptop where ram >= ?
[Laptop{lid=2, Dell XPS, ram=32, price=150000}]
```

**11. Bulk update and delete (mutation queries)**

```java
Transaction t = s.beginTransaction();
int up  = s.createMutationQuery("update Laptop set price = price - 5000 where brand = :b")
           .setParameter("b", "Dell").executeUpdate();
int del = s.createMutationQuery("delete from Laptop where ram < 16 and price < 50000").executeUpdate();
t.commit();
```
```
Hibernate: update Laptop l1_0 set price=(l1_0.price-5000) where l1_0.brand=?
Hibernate: delete from Laptop l1_0 where l1_0.ram<16 and l1_0.price<50000
updated 2, deleted 2
```

The final list still showed `Dell XPS ... price=150000`, because the session had loaded that object **before** the bulk update. Bulk HQL goes straight to the database and **skips the persistence context**, so objects already in memory are stale. Use `refresh` or a new session afterwards. (Only Asus Vivobook 45000 matched the delete; the second deleted row was Dell Inspiron, whose price had just dropped from 50000 to 45000.)

| Method | Returns | For |
|---|---|---|
| `createQuery(hql, Type.class)` / `createSelectionQuery(hql, Type.class)` | `Query<Type>` | select |
| `createMutationQuery(hql)` | `MutationQuery` | update/delete/insert, `executeUpdate()` returns row count |
| `createNativeQuery(sql, Type.class)` | `NativeQuery<Type>` | real SQL |
| `createNamedQuery(name, Type.class)` | `Query<Type>` | `@NamedQuery` |
| `getResultList()` / `getResultStream()` / `getSingleResult()` | list / stream / one | |

---

## 22. Running the projects

```bash
# Linux / macOS (from the project folder)
mvn compile exec:java -Dexec.mainClass=com.telusko.Main
```
```bat
:: Command Prompt
mvn compile exec:java -Dexec.mainClass=com.telusko.Main
```
```powershell
# PowerShell: quote -D arguments
mvn compile exec:java "-Dexec.mainClass=com.telusko.Main"
```

In IntelliJ/VS Code: open the folder (Maven import), click **Run** on `main`. Change `hibernate.connection.password` to your own PostgreSQL password; the lecturer's is `12345678`.

The lecturer's poms target Java 21 (`maven.compiler.source/target`); they compiled and ran on JDK 25 without changes (Hibernate doesn't need Lombok, so there was no annotation-processor problem like in the REST part).

---

## 23. Common errors

| Error | Cause | Fix |
|---|---|---|
| `Unable to locate persister: com.telusko.Alien` / `Unknown entity type ... not annotated '@Entity'` | Class not an entity or not registered | `@Entity` + `@Id` and `addAnnotatedClass(Alien.class)` (or `<mapping class>`) |
| `Entity ... has no identifier` (every `@Entity` must declare an `@Id`) | `@Entity` without `@Id` | Add `@Id` |
| `relation "alien" does not exist` | Table missing | `hbm2ddl.auto=update` or create the table |
| Nothing saved, no error | No transaction/commit | `beginTransaction()` … `commit()` |
| `duplicate key value violates unique constraint "alien_pkey"` | `persist` with an id that exists | `merge`, or generated ids |
| `password authentication failed for user "postgres"` | Wrong password in config | Fix `hibernate.connection.password` |
| `Connection to localhost:5432 refused` | PostgreSQL not running / wrong port | Start the service; check the port |
| `Could not find hibernate.cfg.xml` / config not found | File not in `src/main/resources` or wrong name | Move/rename it |
| `LazyInitializationException ... (no session)` | Accessing a lazy collection after `session.close()` | `join fetch`, access inside the session, or (carefully) EAGER |
| `ObjectNotFoundException: No row with the given identifier exists` | `getReference` proxy for a missing id, accessed | Use `find` and check `null` |
| `attempt to create delete event with null entity` | `remove(null)` (`find` returned null) | Check for null |
| `cannot find symbol: method save(...)` / `update` / `delete` | Hibernate 7 removed them | `persist` / `merge` / `remove` |
| `package javax.persistence does not exist` | Old imports | `jakarta.persistence` |
| `alien_aid` is `null` in a one-to-many | Only the inverse side (`mappedBy`) was set | Set the owning side: `laptop.setAlien(alien)` |

---

## 24. Same thing in Spring Boot (preview)

Later parts (Spring Data JPA, the e-commerce project) don't write `Configuration`/`SessionFactory` at all. Spring Boot builds them from `application.properties`:

```properties
spring.datasource.url=jdbc:postgresql://localhost:5432/telusko
spring.datasource.username=postgres
spring.datasource.password=12345678
spring.jpa.hibernate.ddl-auto=update
spring.jpa.show-sql=true
```

and the code becomes:

```java
public interface AlienRepo extends JpaRepository<Alien, Integer> { }

alienRepo.save(a1);              // persist or merge
alienRepo.findById(103);         // find, wrapped in Optional
alienRepo.deleteById(104);       // remove
```

Hibernate is still doing exactly what you saw in this part, underneath.

---

## Quick Revision

| Topic | Key point |
|---|---|
| Hibernate | Java ORM, implements JPA, has its own native API; built on JDBC |
| Versions | 5 → `javax` (Boot 2), 6 → `jakarta` (Boot 3), 7 → Jakarta Persistence 3.2 (Boot 4) |
| Maven | `org.hibernate.orm:hibernate-core` (old `org.hibernate` is a relocation) + JDBC driver |
| `hibernate.cfg.xml` | In `src/main/resources`; driver, url, username, password, `hbm2ddl.auto`, `show_sql` |
| Dialect | Auto-detected; set only if needed |
| Configuration | Reads config, registers entities (`addAnnotatedClass`), builds the SessionFactory |
| SessionFactory | One per DB, heavy, thread-safe (JPA: `EntityManagerFactory`) |
| Session | Per unit of work, light, not thread-safe, first-level cache (JPA: `EntityManager`) |
| Transaction | Needed for writes; `commit()` / `rollback()` |
| `@Entity`, `@Id` | Mark class as stored; primary key |
| `@Table`, `@Column` | Rename table/column; HQL still uses class/field names |
| `@Transient` | Field not stored |
| `hbm2ddl.auto` | none, validate, update, create, create-drop |
| Create | `persist` (INSERT at flush/commit) |
| Read | `find` (eager, null if missing), `getReference` (lazy proxy, exception on access if missing) |
| Update | Dirty checking or `merge` (SELECT then UPDATE; INSERT if missing; returns managed copy) |
| Delete | `remove(managedObject)` |
| Removed in 7 | `save`, `update`, `saveOrUpdate`, `delete`, `load(Class,id)`; `get` deprecated |
| `@Embeddable` | Value object stored in the owner's table |
| `@OneToOne` | FK in owner, unique |
| `@OneToMany` alone | Extra join table |
| `mappedBy` | Other side owns the FK; set the owning side when saving |
| `@ManyToMany` | Join table |
| Fetch defaults | ToOne EAGER, ToMany LAZY |
| LazyInitializationException | Lazy data touched after session closed |
| States | transient, persistent, detached, removed; `evict`, `clear`, `refresh`, `merge` |
| L1 cache | Per session, always on |
| L2 cache | Per SessionFactory; `hibernate-jcache` + provider (Caffeine/Ehcache), `@Cacheable` + `@Cache` |
| `@GeneratedValue` | AUTO → sequence `_SEQ` increment 50 on PostgreSQL |
| HQL | Entity/field names; parameters `:name`; projections, aggregates, pagination |
| Mutation query | `createMutationQuery(...).executeUpdate()`; bypasses the session's objects |
| Criteria / native / named | Java-built queries / raw SQL / declared on entity |

---

## Check Yourself

1. Why did Demo_02's `session.persist(a1)` fail with "Unable to locate persister"?
<details><summary>Answer</summary>`Alien` wasn't an entity: no `@Entity`/`@Id`, and it wasn't registered with `addAnnotatedClass` (or `<mapping class>`). Hibernate had a database connection but no mapping for the class.</details>

2. Where must `hibernate.cfg.xml` be, and which properties are the minimum?
<details><summary>Answer</summary>On the classpath root, i.e. `src/main/resources/hibernate.cfg.xml` in Maven. Minimum: connection URL, username, password (driver class optional). Usually also `hbm2ddl.auto` and `show_sql`; dialect is detected.</details>

3. Explain `Configuration`, `SessionFactory`, `Session`, `Transaction`, and how many of each an app has.
<details><summary>Answer</summary>`Configuration` reads settings and entity classes and builds the `SessionFactory` (once). `SessionFactory` is heavy and thread-safe: one per database for the whole app. `Session` is a cheap, non-thread-safe unit of work holding the first-level cache: one per request/task. `Transaction` wraps writes: begin, then commit or rollback, per unit of work.</details>

4. In the test without `beginTransaction()`/`commit()`, what happened?
<details><summary>Answer</summary>The table was created (`hbm2ddl.auto=update`) but no INSERT ran and there was no error: `select * from alien` gave 0 rows. The insert was queued but never flushed or committed.</details>

5. Compare `update`, `create`, `create-drop` and `validate` for `hbm2ddl.auto`.
<details><summary>Answer</summary>`update` creates missing tables/columns and keeps data; `create` drops and recreates at startup (data lost); `create-drop` also drops at shutdown; `validate` only checks the schema matches and fails otherwise. Production: `validate`/`none` + migrations.</details>

6. `find` vs `getReference`: when does each run SQL, and what happens for a missing id?
<details><summary>Answer</summary>`find` runs the SELECT immediately and returns `null` if missing. `getReference` returns a proxy with no SQL; the SELECT runs on first access to a non-id field, and for a missing id that access throws `ObjectNotFoundException`.</details>

7. What printed `class = Alien$HibernateProxy$...`, and why must entity classes not be `final`?
<details><summary>Answer</summary>The object from `getReference`. Hibernate generates a runtime subclass (proxy) of the entity that loads data on first use; a final class can't be subclassed.</details>

8. What SQL does `session.merge(a1)` run for an existing id? For a new id? What does it return?
<details><summary>Answer</summary>Existing: SELECT, then UPDATE at commit. New id: SELECT, then INSERT. It returns the managed copy (a different object from `a1`), which you should use afterwards.</details>

9. Your old code uses `session.save()`, `session.update()`, `session.delete()`. What are the Hibernate 7 replacements?
<details><summary>Answer</summary>`persist()`, `merge()` (or just change a managed object), and `remove()`. Also `get()` → `find()` and `load()` → `getReference()`.</details>

10. With `@Table(name="alien_data")` and `@Column(name="a_name")`, write an HQL query by name.
<details><summary>Answer</summary>`from Alien where aname = :n`. HQL uses the entity name and field names; Hibernate converts them to `alien_data` and `a_name` in SQL.</details>

11. What is the difference between `@Embeddable` and a `@OneToOne` entity?
<details><summary>Answer</summary>An embeddable has no table or id; its fields are columns in the owner's table (demo: brand/model/ram inside `Alien`). A `@OneToOne` entity has its own table and id, linked with a foreign key (`laptop_lid`).</details>

12. What tables do you get for `@OneToMany` without `mappedBy` vs with `mappedBy` + `@ManyToOne`?
<details><summary>Answer</summary>Without: three tables (`Alien`, `Laptop`, join table `Alien_Laptop`). With `mappedBy`: two tables, with foreign key `alien_aid` in `Laptop`.</details>

13. You add laptops with `alien.getLaptops().add(laptop)` only, and `alien_aid` is saved as null. Why?
<details><summary>Answer</summary>The `@ManyToOne` field in `Laptop` is the owning side; Hibernate writes the foreign key from it and ignores the `mappedBy` side. Set `laptop.setAlien(alien)` too (a helper like `addLaptop` does both).</details>

14. What are the default fetch types, and what did the EAGER `@OneToMany` change in the SQL?
<details><summary>Answer</summary>`@OneToOne`/`@ManyToOne` EAGER, `@OneToMany`/`@ManyToMany` LAZY. With EAGER, `find(Alien)` used one `left join` query and no later query for the laptops. Loading a laptop then triggered an extra query for its alien's laptops.</details>

15. When do you get `LazyInitializationException`?
<details><summary>Answer</summary>When a lazy association is accessed after the session that loaded the owner has closed (the object is detached). Demo: `Cannot lazily initialize collection of role '...Alien.laptops' with key '101' (no session)`.</details>

16. Persist an object, then call a setter before commit: what SQL runs?
<details><summary>Answer</summary>An INSERT with the values at persist time, then an UPDATE from dirty checking, both at commit.</details>

17. Why did `persist(detached)` give a duplicate-key error instead of an update?
<details><summary>Answer</summary>With manually assigned ids and no `@Version`, Hibernate can't tell a detached object from a new one, so `persist` issues an INSERT, which fails on the primary key. Use `merge` for objects that may exist.</details>

18. First-level vs second-level cache: scope, default, and the evidence from the demo.
<details><summary>Answer</summary>L1: per Session, always on; two finds in one session → one SELECT. L2: per SessionFactory, optional, needs `hibernate-jcache` + a provider + `@Cacheable`/`@Cache`; with it on, a second session's find ran no SELECT (`L2 hits=1`), with it off it ran a SELECT again.</details>

19. Why did the `@GeneratedValue` demo call `nextval` only twice for six inserts?
<details><summary>Answer</summary>Hibernate's sequence uses `increment by 50` with the pooled optimizer: each `nextval` reserves a block of ids that Hibernate hands out from memory.</details>

20. Write HQL for: laptops of brand X sorted by price; count per brand; page 3 with 10 per page.
<details><summary>Answer</summary>`createQuery("from Laptop l where l.brand = :b order by l.price", Laptop.class).setParameter("b", x)`; `createQuery("select brand, count(*) from Laptop group by brand", Object[].class)`; `createQuery("from Laptop order by lid", Laptop.class).setFirstResult(20).setMaxResults(10)`.</details>

21. After a bulk `update Laptop set price = price - 5000 ...`, a laptop object you'd already loaded still shows the old price. Why?
<details><summary>Answer</summary>Mutation queries run directly in the database and don't update objects already in the session (persistence context). Refresh them or use a new session.</details>

22. Criteria API vs HQL vs native SQL: when would you pick each?
<details><summary>Answer</summary>HQL for normal fixed queries (readable, portable). Criteria when the query is built dynamically (optional filters), with type-checked Java code. Native SQL for database-specific features or hand-tuned SQL the ORM can't express.</details>
