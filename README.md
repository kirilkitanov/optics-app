# OpticsApp

### Optical Store Management Software

OpticsApp is a desktop-oriented web application designed to manage the daily operations of optical stores.

The application runs locally and can be accessed through a web browser on the computer where it is installed, as well as from other devices connected to the same local network.

## Features

- **Product Management** – Manage products, categories, brands, models, prices and stock quantities.
- **Inventory Management** – Track product availability and stock movements.
- **Customer Orders** – Create, manage and track customer orders.
- **Delivery Management** – Register and manage product deliveries.
- **Customer Management** – Maintain customer information and history.
- **Supplier Management** – Manage suppliers and their information.
- **Payment Management** – Record and track payments.
- **Stocktakes** – Perform inventory counts and calculate stock differences.
- **Reports and Statistics** – Generate reports for sales, deliveries, payments, stock and financial information.
- **Activity History** – Track important actions performed in the application.
- **Excel Integration** – Import and export data using Excel files.
- **Data Backup** – Create and manage database backups.
- **User Management and Access Control** – Manage application users and their permissions.

## Screenshots

### Home

<p align="center">
  <img src="screenshots/home.png" alt="Home" width="900">
</p>

### Product Management

<p align="center">
  <img src="screenshots/products.png" alt="Product Management" width="900">
</p>

### Customer Management

<p align="center">
  <img src="screenshots/customers.png" alt="Customer Management" width="900">
</p>

### Customer Orders

<p align="center">
  <img src="screenshots/orders.png" alt="Customer Orders" width="900">
</p>

### Order Details

<p align="center">
  <img src="screenshots/order.png" alt="Order Details" width="900">
</p>

### Delivery Management

<p align="center">
  <img src="screenshots/deliveries.png" alt="Delivery Management" width="900">
</p>

### Payment Management

<p align="center">
  <img src="screenshots/payments.png" alt="Payment Management" width="900">
</p>

### Stocktakes

<p align="center">
  <img src="screenshots/stocktake.png" alt="Stocktakes" width="900">
</p>

### Reports and Statistics

<p align="center">
  <img src="screenshots/reports1.png" alt="Reports and Statistics" width="900">
</p>

<p align="center">
  <img src="screenshots/reports2.png" alt="Reports and Statistics" width="900">
</p>

### System Management

<p align="center">
  <img src="screenshots/system.png" alt="System Management" width="900">
</p>

## Architecture

The application follows a layered architecture:

- **Controller** – Handles HTTP requests and application navigation.
- **Service** – Contains business logic.
- **Repository** – Handles database access.
- **Model** – Represents application entities.
- **View** – Provides the user interface using Thymeleaf templates.

## Technologies

- Java 21
- Spring Boot
- Spring MVC
- Spring Data JPA
- Hibernate
- Spring Security
- Thymeleaf
- SQLite
- Apache POI
- Maven

## Project Status

OpticsApp is actively developed. Its core functionality has been implemented, and the application continues to be improved.

## Copyright and Usage

Copyright © 2026 Kiril Kitanov. All rights reserved.

This repository is public for viewing and evaluation purposes only. The project is not distributed under an open-source license.

No permission is granted to copy, modify, distribute, sublicense or use this software for commercial purposes without prior written permission from the author, except where permitted by applicable law and GitHub's Terms of Service.

Third-party libraries and dependencies remain subject to their respective licenses.

---

# OpticsApp

### Софтуер за управление на оптични магазини

OpticsApp е настолно ориентирано уеб приложение, предназначено за управление на ежедневната дейност на оптични магазини.

Приложението работи локално и може да се използва чрез уеб браузър както на компютъра, на който е инсталирано, така и от други устройства, свързани към същата локална мрежа.

## Функционалности

- **Управление на продукти** – Управление на продукти, категории, марки, модели, цени и наличности.
- **Управление на складови наличности** – Проследяване на наличностите и движенията на стоките.
- **Клиентски поръчки** – Създаване, управление и проследяване на клиентски поръчки.
- **Управление на доставки** – Регистриране и управление на доставки на продукти.
- **Управление на клиенти** – Съхраняване на информация за клиенти и тяхната история.
- **Управление на доставчици** – Управление на доставчици и тяхната информация.
- **Управление на плащания** – Регистриране и проследяване на плащания.
- **Ревизии** – Извършване на складови ревизии и изчисляване на разликите в наличностите.
- **Справки и статистики** – Генериране на справки за продажби, доставки, плащания, складови наличности и финансова информация.
- **История на действията** – Проследяване на важните действия, извършени в приложението.
- **Работа с Excel** – Импорт и експорт на данни чрез Excel файлове.
- **Архивиране на данни** – Създаване и управление на резервни копия на базата данни.
- **Управление на потребители и права за достъп** – Управление на потребителите и техните права в приложението.

## Снимки от приложението

### Начален екран

<p align="center">
  <img src="screenshots/home.png" alt="Начален екран" width="900">
</p>

### Управление на продукти

<p align="center">
  <img src="screenshots/products.png" alt="Управление на продукти" width="900">
</p>

### Управление на клиенти

<p align="center">
  <img src="screenshots/customers.png" alt="Управление на клиенти" width="900">
</p>

### Клиентски поръчки

<p align="center">
  <img src="screenshots/orders.png" alt="Клиентски поръчки" width="900">
</p>

### Детайли на поръчка

<p align="center">
  <img src="screenshots/order.png" alt="Детайли на поръчка" width="900">
</p>

### Управление на доставки

<p align="center">
  <img src="screenshots/deliveries.png" alt="Управление на доставки" width="900">
</p>

### Управление на плащания

<p align="center">
  <img src="screenshots/payments.png" alt="Управление на плащания" width="900">
</p>

### Ревизии

<p align="center">
  <img src="screenshots/stocktake.png" alt="Ревизии" width="900">
</p>

### Справки и статистики

<p align="center">
  <img src="screenshots/reports1.png" alt="Справки и статистики" width="900">
</p>

<p align="center">
  <img src="screenshots/reports2.png" alt="Справки и статистики" width="900">
</p>

### Системно управление

<p align="center">
  <img src="screenshots/system.png" alt="Системно управление" width="900">
</p>

## Архитектура

Приложението следва многослойна архитектура:

- **Controller** – Обработва HTTP заявките и навигацията в приложението.
- **Service** – Съдържа бизнес логиката.
- **Repository** – Отговаря за достъпа до базата данни.
- **Model** – Представя обектите и данните в приложението.
- **View** – Осигурява потребителския интерфейс чрез Thymeleaf шаблони.

## Използвани технологии

- Java 21
- Spring Boot
- Spring MVC
- Spring Data JPA
- Hibernate
- Spring Security
- Thymeleaf
- SQLite
- Apache POI
- Maven

## Състояние на проекта

OpticsApp е в процес на активно разработване. Основните функционалности са реализирани, като приложението продължава да се усъвършенства.

## Авторски права и условия за използване

Copyright © 2026 Kiril Kitanov. Всички права запазени.

Това хранилище е публично с цел разглеждане и оценка на проекта. Софтуерът не се разпространява под лиценз с отворен код.

Не се предоставя разрешение за копиране, промяна, разпространение, сублицензиране или използване на софтуера за търговски цели без предварително писмено разрешение от автора, освен в случаите, допустими от приложимото законодателство и Условията за ползване на GitHub.

Библиотеките и зависимостите на трети страни остават подчинени на съответните им лицензи.