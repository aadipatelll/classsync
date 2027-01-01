output "host" {
  description = "Address of the primary node."
  value       = aws_elasticache_replication_group.this.primary_endpoint_address
}

output "secret_arn" {
  description = "Secrets Manager entry with the password."
  value       = aws_secretsmanager_secret.this.arn
}
