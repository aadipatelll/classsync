output "cluster_name" {
  description = "For: aws eks update-kubeconfig --name <cluster_name>"
  value       = module.cluster.name
}

output "database_url" {
  description = "Value for database.url in the Helm chart."
  value       = "jdbc:postgresql://${module.database.endpoint}/classsync?sslmode=require"
}

output "database_secret_arn" {
  description = "Secrets Manager entry with the database password. RDS creates and rotates it."
  value       = module.database.secret_arn
}

output "cache_host" {
  description = "Value for cache.host in the Helm chart."
  value       = module.cache.host
}

output "cache_secret_arn" {
  description = "Secrets Manager entry with the Redis password."
  value       = module.cache.secret_arn
}

output "registry_urls" {
  description = "Where to push the Docker images."
  value       = module.registry.urls
}
