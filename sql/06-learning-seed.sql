INSERT INTO skill_topics (skill_id, title)
SELECT s.id, t.title FROM (VALUES
 ('Java','Коллекции'),('Java','Исключения'),('Spring','Dependency Injection'),('Spring','REST API'),
 ('SQL','JOIN'),('SQL','Агрегация'),('PostgreSQL','Индексы'),('Git','Ветки'),('Docker','Образы')
) AS t(skill,title) JOIN skills s ON s.name=t.skill
ON CONFLICT DO NOTHING;

INSERT INTO skill_materials (skill_id,title,url,format,minutes)
SELECT s.id, m.title, m.url, m.format, m.minutes FROM (VALUES
 ('Java','Collections Framework','https://dev.java/learn/api/collections-framework/','documentation',60),
 ('Spring','Building a RESTful Web Service','https://spring.io/guides/gs/rest-service','practice',30),
 ('SQL','The SQL Language','https://www.postgresql.org/docs/current/tutorial-sql.html','documentation',60),
 ('PostgreSQL','Indexes','https://www.postgresql.org/docs/current/indexes.html','documentation',45),
 ('Git','Git Branching','https://git-scm.com/book/en/v2/Git-Branching-Branches-in-a-Nutshell','book',20),
 ('Docker','Docker workshop','https://docs.docker.com/get-started/workshop/','practice',90)
) AS m(skill,title,url,format,minutes) JOIN skills s ON s.name=m.skill
WHERE NOT EXISTS (SELECT 1 FROM skill_materials old WHERE old.skill_id=s.id AND old.url=m.url);

WITH resources(skill,topic,url) AS (VALUES
    ('Hibernate','Маппинг сущностей','https://hibernate.org/orm/documentation/'),
    ('Maven','Жизненный цикл сборки','https://maven.apache.org/guides/introduction/introduction-to-the-lifecycle.html'),
    ('Gradle','Задачи сборки','https://docs.gradle.org/current/userguide/tutorial_using_tasks.html'),
    ('Kotlin','Null safety','https://kotlinlang.org/docs/null-safety.html'),
    ('Linux','Процессы и сигналы','https://man7.org/linux/man-pages/man7/signal.7.html'),
    ('REST','HTTP-методы','https://developer.mozilla.org/en-US/docs/Web/HTTP/Reference/Methods'),
    ('Kafka','Партиции и группы потребителей','https://kafka.apache.org/documentation/'),
    ('JUnit','Жизненный цикл теста','https://junit.org/junit5/docs/current/user-guide/'),
    ('Python','Структуры данных','https://docs.python.org/3/tutorial/datastructures.html'),
    ('Django','Модели и запросы','https://docs.djangoproject.com/en/stable/topics/db/'),
    ('FastAPI','Валидация параметров','https://fastapi.tiangolo.com/tutorial/'),
    ('Go','Интерфейсы','https://go.dev/tour/methods/9'),
    ('C#','Типы и интерфейсы','https://learn.microsoft.com/en-us/dotnet/csharp/'),
    ('.NET','Внедрение зависимостей','https://learn.microsoft.com/en-us/dotnet/core/extensions/dependency-injection'),
    ('C++','Управление временем жизни объектов','https://isocpp.org/faq'),
    ('Node.js','Цикл событий','https://nodejs.org/en/learn/asynchronous-work/event-loop-timers-and-nexttick'),
    ('Redis','Структуры данных','https://redis.io/docs/latest/develop/data-types/'),
    ('RabbitMQ','Очереди и маршрутизация','https://www.rabbitmq.com/tutorials'),
    ('gRPC','Контракт и сериализация','https://grpc.io/docs/what-is-grpc/core-concepts/'),
    ('MongoDB','Моделирование документов','https://www.mongodb.com/docs/manual/data-modeling/'),
    ('ClickHouse','Колонночное хранение','https://clickhouse.com/docs'),
    ('JavaScript','Обещания и асинхронность','https://developer.mozilla.org/en-US/docs/Web/JavaScript/Guide/Using_promises'),
    ('TypeScript','Сужение типов','https://www.typescriptlang.org/docs/handbook/2/narrowing.html'),
    ('HTML/CSS','Flexbox','https://developer.mozilla.org/en-US/docs/Web/CSS/CSS_flexible_box_layout'),
    ('React','Состояние компонентов','https://react.dev/learn/managing-state'),
    ('Vue','Реактивность','https://vuejs.org/guide/essentials/reactivity-fundamentals.html'),
    ('Angular','Компоненты','https://angular.dev/guide/components'),
    ('Kubernetes','Pod и Deployment','https://kubernetes.io/docs/concepts/workloads/'),
    ('CI/CD','Конвейер сборки','https://docs.gitlab.com/ci/pipelines/'),
    ('Terraform','Состояние инфраструктуры','https://developer.hashicorp.com/terraform/language/state'),
    ('Nginx','Обратный прокси','https://nginx.org/en/docs/http/ngx_http_proxy_module.html'),
    ('Prometheus/Grafana','Запросы PromQL','https://prometheus.io/docs/prometheus/latest/querying/basics/'),
    ('Pandas/NumPy','Группировка данных','https://pandas.pydata.org/docs/user_guide/groupby.html'),
    ('Machine Learning','Оценка модели','https://scikit-learn.org/stable/modules/model_evaluation.html'),
    ('Deep Learning','Автоматическое дифференцирование','https://docs.pytorch.org/tutorials/beginner/basics/autogradqs_tutorial.html'),
    ('Apache Spark','DataFrame и Spark SQL','https://spark.apache.org/docs/latest/sql-programming-guide.html'),
    ('Apache Airflow','Графы задач','https://airflow.apache.org/docs/apache-airflow/stable/'),
    ('BI-инструменты','Моделирование для отчётов','https://learn.microsoft.com/en-us/power-bi/transform-model/'),
    ('Тестирование ПО','Классы эквивалентности','https://www.istqb.org/certifications/certified-tester-foundation-level'),
    ('Postman','Проверки ответов API','https://learning.postman.com/docs/'),
    ('Автотесты UI/API','Локаторы и ожидания','https://playwright.dev/docs/locators'),
    ('Android SDK','Жизненный цикл Activity','https://developer.android.com/guide/components/activities/activity-lifecycle'),
    ('Swift / iOS','Управление состоянием SwiftUI','https://developer.apple.com/documentation/swiftui/model-data'),
    ('Системный анализ','Диаграммы UML','https://www.omg.org/spec/UML/'),
    ('1С','Модель данных платформы','https://v8.1c.ru/platforma/')
), catalog AS (
    SELECT s.id,r.topic,r.url FROM resources r JOIN skills s ON s.name=r.skill
), topics AS (
    INSERT INTO skill_topics SELECT id,topic FROM catalog ON CONFLICT DO NOTHING
)
INSERT INTO skill_materials(skill_id,title,url,format,minutes)
SELECT id,topic,url,'documentation',45 FROM catalog c
WHERE NOT EXISTS (SELECT 1 FROM skill_materials m WHERE m.skill_id=c.id AND m.url=c.url);

INSERT INTO skill_dependencies(skill_id,prerequisite_skill_id)
VALUES (8,1),(9,1),(10,1),(14,1),(12,2),(13,2),(7,11)
ON CONFLICT DO NOTHING;
