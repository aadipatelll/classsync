variable "name" {
  description = "Name prefix."
  type        = string
}

variable "vpc_id" {
  description = "VPC to use."
  type        = string
}

variable "subnet_ids" {
  description = "Private subnets in at least two zones."
  type        = list(string)
}

variable "allowed_security_group_id" {
  description = "Security group of the cluster, the only one that may connect."
  type        = string
}

variable "instance_class" {
  description = "RDS instance size."
  type        = string
}
