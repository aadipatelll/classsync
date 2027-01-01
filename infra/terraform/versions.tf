terraform {
  required_version = ">= 1.11"

  required_providers {
    aws = {
      source  = "hashicorp/aws"
      version = "~> 6.0"
    }
    random = {
      source  = "hashicorp/random"
      version = "~> 3.7"
    }
  }

  # State records what Terraform created. A team keeps it in S3, so everyone shares one copy, and the lock file stops
  # two people from applying at the same time. The bucket has to exist first, with versioning and encryption on.
  #
  # backend "s3" {
  #   bucket       = "classsync-terraform-state"
  #   key          = "production/terraform.tfstate"
  #   region       = "ca-central-1"
  #   encrypt      = true
  #   use_lockfile = true
  # }
}

provider "aws" {
  region = var.region

  default_tags {
    tags = {
      Project     = var.name
      Environment = var.environment
      ManagedBy   = "terraform"
    }
  }
}
