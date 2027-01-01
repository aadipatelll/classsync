variable "name" {
  description = "Name prefix."
  type        = string
}

variable "vpc_cidr" {
  description = "Address range of the VPC."
  type        = string
}

variable "zones" {
  description = "Availability zones to use."
  type        = list(string)
}
