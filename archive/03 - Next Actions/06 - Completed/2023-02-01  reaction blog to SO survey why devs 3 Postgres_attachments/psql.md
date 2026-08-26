# On the Ascendance of PostgreSQL

The Stackoverflow 2022 survey report is out, and it's jam-packed with good stuff. I want to take a moment to analyze one section of the report near and dear to my heart (and brain!): *databases*. The survey polled more than 63,000 people on which databases they most preferred. In total, MySQL won out 46.85% to 43.59% across all respondents. But, importantly: across those who self-identified as a _professionals_ (as opposed to a student), PostgreSQL won 46.48 to 45.68. Just barely a win, but a win, nonetheless. What a _remarkable_ thing. So, finally, our long nightmare is over: people are giving PostgreSQL the love it deserves. Finally.

Now, I'm a bit biased. I leaped for joy when Oracle bought and then tried to sabotage MySQL some years ago. It meant, at long last, people would have a good reason to take a second look at PostgreSQL. Remember, databases endure. They're one of the most complex pieces of the stack to unseat. So I think PostgreSQL is the better tool and deserves to be more popular. 

I am also a wee bit worried that MySQL won out across those who self-identified as learning to code. I can only hazard guesses as to why it seems to be what people first reach for in 2023. I know why it was the first thing folks went to 20 years ago. It was everywhere. It's the "M" in the "LAMP" architecture, for Pete's sake!! It was easy to install on every operating system and was open source. Contrast this with PostgreSQL, which didn't even work on Windows, the platform on which most developers write code, until version 8.0 in 2005, a full 13 years after debuting. It's not hard to imagine why PostgreSQl's upkeep was so much slower. PostgreSQL ceded a lot of ground. 

So while MySQL's inertia means it's still the first thing those learning to code reach for, I hope that will change. PostgreSQL is a fantastic tool. And in today's world with Docker containers, it's trivially easy to get a working PostgreSQL _or_ mySQl instance up and running. Here's a definition you could use for your `docker-compose.yaml` file: 


```yaml
version: '3'
services:
  Postgres:
    image: postgres:latest
    environment:
      - POSTGRES_USER=postgres
      - PGUSER=postgres
      - POSTGRES_NAME=postgres
      - POSTGRES_PASSWORD=postgres
    ports:
      - "5432:5432"
```

Then just run: 

```shell
docker-compose up 
```

Assuming you've installed the `psql` CLI, you can connect with: 

```shell
PGPASSWORD=postgres psql -U postgres -h localhost postgres 
```

Easy!  

I can see why the so-called professionals love PostgreSQL. It is about as good as it gets, and it is hard to beat the price! 

PostgreSQL has all the usual features: ACID compliance, scalability, data integrity, excellent security, etc., etc. Now I know you're not all that impressed with this stuff today when plenty of SQL (and some No/NewSQL!) databases purport to offer it, but it is essential! Remember, there was a time when MySQL (3 and earlier's) default backend engine - MyIASM  - would happily accept DDL foreign key references enforcing data integrity and then quietly _ignore_ them, letting the users put whatever they wanted in. If I can't trust my database to hold correctly - literally hold on to it - then it's hardly a _database_, more just... a _base_.

I love it because it works well in Spring and Java applications. So whether you're using reactive APIs or plan on using the new project Loom with the traditional JDBC APIs, you can bet your bottom dollar PostgreSQL offers a great developer experience, performs well and meets your usecases. Going a step further, PostgreSQL was one of the early databases to support MVCC, a pattern designed to keep consistency for both reads and writes without blocking each other. 
 
Now, would I say it does _everything_ you'd ever need, as well as the most expensive databases, like Oracle? Probably not. But that's not the value proposition, folks! It's the fact that it does  _most_ of what I want. And the exhaustive _community_ fills in the gaps. 

I remember learning in 2008 about something called [Compiere](https://en.wikipedia.org/wiki/Compiere), an open-source ERP system written using Java (and Swing! Good o' Swing...) that made extensive use of the Oracle database. But somebody - I forget who (EnterpriseDB, maybe?) - had introduced compatibility features to PostgreSQL such that this sprawling, purpose-built  ERP system could be made to run on PostgreSQL. Amazing! That's way beyond compliance with just the specs!

There are a _ton_ of projects aimed at building on PostgreSQL and adding Oracle compatibility. **EnterpriseDB** is one. It's a company and project that has endured today, albeit as a brand of Great Hill Partners, since 2019. Amazing! EnterpriseDB isn't alone. Many projects out there purport to teach PostgreSQL new tricks and extend its oracle compatibility layer. [ORAFCE](https://github.com/orafce/orafce) is one effort. Another is https://github.com/IvorySQL/IvorySQL, which builds on the ORAFCE. 

And this, my friends, speaks to the heart of why I love PostgreSQL so much: it's extensible! There are a ton of projects that change the paradigms supported by PostgreSQL:

* Citrus gives you distributed tables for PostgreSQL.
* Greenplum, now a part of VMware, debuted in 2005 and is a big data database based on the MPP architecture and PostgreSQL.
* TimescaleDB is a time-series database, like Netflix Atlas, Prometheus, or DataDog, built into PostgreSQL. 
* Neon Cloud provides bottomless storage for PostgreSQL
* YugabyteDB, whose founders created Apache Cassandra and HBase, among other things, provides a horizontally scalable engine for PostgreSQL.
* EnterpriseDB provides an industrial-grade distribution of PostgreSQL.
* [`pgbouncer` ](https://www.pgbouncer.org/) is a lightweight connection pooler for PostgreSQL.
* `pgbackrest` provides trivial, automated backup and restore


There are tons of extensions to Postgres' type system, too: 
PostGIS provides geospatial queries and capabilities for PostgreSQL

* `btree_gin` and `btree_gist` add new BTREE types.
* `cites` supports case-insensitive string values
* `cube`  adds multidimensional cube types
* `dblink` makes it possible to treat a remote PostgreSQL database as local.
* the `earthdistance` module provides two different approaches to calculating great circle distances on the surface of the Earth.
* `file_fdw` is a _foreign data wrapper_ (of which there are many)  to access data files in the server's file system.
* `http` makes it possible to issue HTTP requests from PostgreSQL.
* `isn` provides data types for the following international product numbering standards: EAN13, UPC, ISBN (books), ISMN (music), and ISSN (serials).
* `pg_cron` supports running periodic jobs within PostgreSQL.
* `pg_trgm` makes it possible to determine the similarity of alphanumeric text based on trigram matching and index operator classes that support fast searching for similar strings.
* `pg_audit`  provides detailed session and object audit logging via the standard logging facility supplied by PostgreSQL
* `pgcrypto` provides cryptographic functions for PostgreSQL. No bitcoin is required, mercifully!

And there are even extensions to the languages by which you can wield PostgreSQL's type system! For example, PostgreSQL supports several alternatives to PG/PSQL as languages in which you can write functions. 

* `plcoffee` - run Coffee Script in PostgreSQL with PL/Coffeescript (v8)
* `pljava` supports using [the Java language in PostgreSQL](https://tada.github.io/pljava)
* `plls` supports using the LiveScript language
plv8 lets you run JavaScript using the Google V8 OSS JavaScript engine (on which Node.js was initially based)

And nowadays, it is trivial to spin up a PostgreSQL instance anywhere you would like it, on any major cloud vendor. Indeed, all cloud vendors have horizontally scalable, bottomless integrations for their various PostgreSQL instances. 

PostgreSQL is ubiquitous, multipurpose, robust, extensible, fast, scalable, and more. The StackOverflow survey results are surprising, in my mind, only because the results were even close: PostgreSQL is amazing! Have you tried it yet? You should. 
