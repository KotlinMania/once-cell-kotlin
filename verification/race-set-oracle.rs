// Build unchanged upstream once_cell without fetching dependencies:
// rustc --crate-name once_cell --crate-type rlib --edition 2021 --cfg 'feature="std"' --cfg 'feature="alloc"' --cfg 'feature="race"' tmp/once_cell/src/lib.rs -o build/rust-kotlin-race/libonce_cell.rlib
// rustc --test --edition 2021 --extern once_cell=build/rust-kotlin-race/libonce_cell.rlib verification/race-set-oracle.rs -o build/rust-kotlin-race/set-oracle
// build/rust-kotlin-race/set-oracle
use once_cell::race::{OnceNonZeroUsize, OnceBool, OnceRef, OnceBox};
use std::num::NonZeroUsize;

#[test]
fn nonzero_rejection_is_unit_and_preserves_the_first_value() {
    let cell = OnceNonZeroUsize::new();
    assert_eq!(cell.set(NonZeroUsize::new(7).unwrap()), Ok(()));
    let rejected: Result<(), ()> = cell.set(NonZeroUsize::new(9).unwrap());
    assert_eq!(rejected, Err(()));
    assert_eq!(cell.get().unwrap().get(), 7);
}
#[test]
fn bool_rejection_is_unit_and_preserves_false() {
    let cell = OnceBool::new();
    assert_eq!(cell.set(false), Ok(()));
    let rejected: Result<(), ()> = cell.set(true);
    assert_eq!(rejected, Err(()));
    assert_eq!(cell.get(), Some(false));
}
#[test]
fn reference_rejection_is_unit_and_preserves_identity() {
    let first = String::from("equal");
    let second = String::from("equal");
    let cell = OnceRef::new();
    assert_eq!(cell.set(&first), Ok(()));
    let rejected: Result<(), ()> = cell.set(&second);
    assert_eq!(rejected, Err(()));
    assert!(std::ptr::eq(cell.get().unwrap(), &first));
}
#[test]
fn box_rejection_returns_the_candidate_instead_of_unit() {
    let first = Box::new(String::from("equal"));
    let second = Box::new(String::from("equal"));
    let first_ptr = &*first as *const String;
    let second_ptr = &*second as *const String;
    let cell = OnceBox::new();
    assert_eq!(cell.set(first), Ok(()));
    let rejected: Result<(), Box<String>> = cell.set(second);
    assert_eq!(&*rejected.unwrap_err() as *const String, second_ptr);
    assert_eq!(cell.get().unwrap() as *const String, first_ptr);
}
