# WeldStock Inventory — Workspace Governance & Automation Rules

## Multi-Agent Hierarchy (Mirrors Project Apex)
- **Root Coordinator (`weldstock-pm`)**: Project Manager & Delivery Controller
- **Business Analysis (`weldstock-ba`)**: BRD, PRD, Feature Spec (`spec.md`)
- **Cross-Tier Architecture (`weldstock-tech-lead`)**: End-to-End API & Schema Governance
- **Database Creation (`weldstock-db`)**: Neon Serverless PostgreSQL + H2 Compatibility
- **Java Backend (`weldstock-java`)**: Java 21 LTS + Spring Boot 3.2.3 on Render Docker
- **Android UI Expert (`weldstock-android`)**: BigBasket/Instamart-style Jetpack Compose Mobile App
- **Cloud Deploy & QA (`weldstock-deploy-qa`)**: Neon + Render + Firebase APK Portal + Emulator & Live API E2E

## Automatic GitHub Synchronization
- Remote repository: `https://github.com/pushpendrarait/weldstock-inventory` (`main` branch)
- Commit and push after updates, deployments, and APK builds.
