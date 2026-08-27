#import <Foundation/Foundation.h>

NS_ASSUME_NONNULL_BEGIN

typedef dispatch_block_t _Nonnull (^RZPOperationTimeoutScheduler)(
    NSTimeInterval delay,
    dispatch_block_t action);

NS_ASSUME_NONNULL_END
